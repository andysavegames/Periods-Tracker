package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alerts.AlertScheduler
import com.example.alerts.DeepLinkActions
import com.example.alerts.NotificationHelper
import com.example.domain.ApkUpdateDownloader
import com.example.domain.LabFreeRule
import com.example.domain.ModularBackupArchiver
import com.example.domain.OnboardingGateState
import com.example.domain.ScheduleEngine
import com.example.ui.AppTab
import com.example.ui.PeriodTimerViewModel
import com.example.ui.PhotoScanTarget
import com.example.ui.components.ApkDownloadProgressDialog
import com.example.ui.components.ComputerLabReviewCompareDialog
import com.example.ui.components.MinimizedDownloadBanner
import com.example.ui.components.ParsedBellReviewDialog
import com.example.ui.components.ParsedTimetableReviewDialog
import com.example.ui.components.PeriodEditSheet
import com.example.ui.components.PhotoCropRotateDialog
import com.example.ui.components.SelectiveBackupImportDialog
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.screens.DayScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.NowScreen
import com.example.ui.screens.OnboardingLoadingScreen
import com.example.ui.screens.OnboardingWizardScreen
import com.example.ui.screens.SettingsGroup
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WeekScreen
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.NavyHero
import com.example.ui.theme.PeriodTimerTheme
import com.example.ui.theme.TabularClockStyle

class MainActivity : ComponentActivity() {

    private val viewModel: PeriodTimerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val appData by viewModel.appData.collectAsStateWithLifecycle()
            PeriodTimerTheme(themeMode = appData.theme) {
                PeriodTimerAppShell(
                    viewModel = viewModel,
                    onLaunchDeskMode = {
                        startActivity(Intent(this, DeskModeActivity::class.java))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val navAction = intent?.getStringExtra(DeepLinkActions.EXTRA_NAV_ACTION)
        if (navAction != null) {
            viewModel.handleDeepLink(navAction)
            intent.removeExtra(DeepLinkActions.EXTRA_NAV_ACTION)
        }
    }
}

@Composable
private fun PeriodTimerAppShell(
    viewModel: PeriodTimerViewModel,
    onLaunchDeskMode: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val appData by viewModel.appData.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedDayDate by viewModel.selectedDayDate.collectAsStateWithLifecycle()
    val editTarget by viewModel.editTarget.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val showBackupNudge by viewModel.showBackupNudge.collectAsStateWithLifecycle()
    val lastImportResult by viewModel.lastImportResult.collectAsStateWithLifecycle()
    val isScanningBellImage by viewModel.isScanningBellImage.collectAsStateWithLifecycle()
    val pendingBellParse by viewModel.pendingBellParse.collectAsStateWithLifecycle()
    val isScanningTimetableImage by viewModel.isScanningTimetableImage.collectAsStateWithLifecycle()
    val pendingTimetableParse by viewModel.pendingTimetableParse.collectAsStateWithLifecycle()
    val isScanningLabTeacherImage by viewModel.isScanningLabTeacherImage.collectAsStateWithLifecycle()
    val pendingLabTeacherParse by viewModel.pendingLabTeacherParse.collectAsStateWithLifecycle()
    val activePhotoSession by viewModel.activePhotoSession.collectAsStateWithLifecycle()
    val pendingPhotoCrop by viewModel.pendingPhotoCrop.collectAsStateWithLifecycle()
    val isAiVisionScanning by viewModel.isAiVisionScanning.collectAsStateWithLifecycle()
    val aiVisionErrorBanner by viewModel.aiVisionErrorBanner.collectAsStateWithLifecycle()
    val liveLabStatus by viewModel.liveLabStatus.collectAsStateWithLifecycle()
    val pendingBackupImport by viewModel.pendingBackupImport.collectAsStateWithLifecycle()
    val draftState by viewModel.draftState.collectAsStateWithLifecycle()
    val autoBackupConfig by viewModel.autoBackupConfig.collectAsStateWithLifecycle()
    val autoBackupFiles by viewModel.autoBackupFiles.collectAsStateWithLifecycle()
    val isRunningAutoBackup by viewModel.isRunningAutoBackup.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val updateCheckResult by viewModel.updateCheckResult.collectAsStateWithLifecycle()
    val pendingUpdatePrompt by viewModel.pendingUpdatePrompt.collectAsStateWithLifecycle()
    val updateDownloadState by viewModel.updateDownloadState.collectAsStateWithLifecycle()
    val needsInstallUnknownApps by viewModel.needsInstallUnknownAppsPermission.collectAsStateWithLifecycle()
    val onboardingGateState by viewModel.onboardingGateState.collectAsStateWithLifecycle()
    val onboardingWizardState by viewModel.onboardingWizardState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingSaveBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingSaveLabel by remember { mutableStateOf("File") }

    // Track permission status and refresh when returning from background or system settings
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    var hasExactAlarm by remember { mutableStateOf(AlertScheduler.canScheduleExactAlarms(context)) }
    var hasCompletedInitialResume by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.setAppInForeground(true)
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.setAppInForeground(false)
                }
                Lifecycle.Event.ON_RESUME -> {
                    hasNotifPerm = NotificationHelper.hasNotificationPermission(context)
                    hasExactAlarm = AlertScheduler.canScheduleExactAlarms(context)
                    if (hasCompletedInitialResume) {
                        viewModel.refreshSystemSurfacesNow()
                    } else {
                        hasCompletedInitialResume = true
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.setAppInForeground(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        if (granted) {
            viewModel.refreshSystemSurfacesNow()
            viewModel.showMessage("Notifications enabled for Period Timer.")
        } else {
            viewModel.showMessage("Notifications denied — enable in Android Settings anytime.")
        }
    }

    var requestedSettingsGroup by remember { mutableStateOf<SettingsGroup?>(null) }

    val spreadsheetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDisplayName(context, uri)
            viewModel.importSpreadsheet(uri, fileName)
        }
    }

    val backupJsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreBackupFromUri(uri)
        }
    }

    // Zero-permission SAF folder picker for optional Auto-Backup folder mirroring
    val autoBackupFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val label = resolveTreeFolderLabel(treeUri)
            viewModel.setAutoBackupCustomFolder(treeUri, label)
        }
    }

    // Zero-permission Android Photo Picker for scanning bell notice images offline
    val bellNoticePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.scanBellNoticeImage(uri)
        }
    }

    // Zero-permission Android Photo Picker for scanning printed weekly timetable photos offline
    val timetablePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.scanTimetableImage(uri)
        }
    }

    // Zero-permission Android Photo Picker for uploading another teacher's timetable photo (Computer Lab free)
    val labTeacherPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.scanLabTeacherTimetablePhoto(uri)
        }
    }

    // Zero-permission SAF picker for uploading another teacher's Excel/CSV timetable (Computer Lab free)
    val labTeacherSpreadsheetPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDisplayName(context, uri)
            viewModel.importLabTeacherSpreadsheet(uri, fileName)
        }
    }

    // Zero-permission system Ringtone Picker for custom bell chimes
    val bellChimePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            @Suppress("DEPRECATION")
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (pickedUri != null) {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull().orEmpty().ifBlank { "Phone tone" }
                viewModel.setCustomBellChime(pickedUri.toString(), title)
            }
        }
    }

    val openExternalUrlAction: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }.onFailure { err ->
            viewModel.showMessage("Could not open browser: ${err.message}")
        }
    }

    val unknownAppSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onUnknownAppSourcesSettingsReturned()
    }

    LaunchedEffect(needsInstallUnknownApps) {
        if (needsInstallUnknownApps) {
            viewModel.consumeInstallUnknownAppsRequest()
            runCatching {
                unknownAppSourcesLauncher.launch(
                    ApkUpdateDownloader.createUnknownAppSourcesSettingsIntent(context)
                )
            }.onFailure { err ->
                viewModel.showMessage("Open Settings -> Install unknown apps -> Period Timer (${err.message})")
            }
        }
    }

    // Zero-permission Storage Access Framework launchers for saving TXT, PDF, and ZIP files
    fun writePendingBytesToUri(uri: Uri?) {
        val bytes = pendingSaveBytes
        val label = pendingSaveLabel
        pendingSaveBytes = null
        if (uri != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: error("Unable to open destination file.")
            }.onSuccess {
                viewModel.showMessage("$label saved successfully.")
            }.onFailure { err ->
                viewModel.showMessage("Could not save file: ${err.message}")
            }
        }
    }

    val saveTxtDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> writePendingBytesToUri(uri) }

    val savePdfDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> writePendingBytesToUri(uri) }

    val saveZipDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> writePendingBytesToUri(uri) }

    val saveBinaryExportAction: (String, String, ByteArray, String) -> Unit = { fileName, mimeType, bytes, label ->
        pendingSaveBytes = bytes
        pendingSaveLabel = label
        when (mimeType) {
            "application/pdf" -> savePdfDocumentLauncher.launch(fileName)
            "application/zip" -> saveZipDocumentLauncher.launch(fileName)
            else -> saveTxtDocumentLauncher.launch(fileName)
        }
    }

    val shareBinaryExportAction: (String, String, String, ByteArray) -> Unit = { fileName, mimeType, subject, bytes ->
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val outFile = File(exportDir, safeName)
            outFile.writeBytes(bytes)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, subject))
        }.onFailure { err ->
            viewModel.showMessage("Could not share file: ${err.message}")
        }
    }

    val launchTimetablePhotoScan: () -> Unit = {
        timetablePhotoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchBellNoticePhotoScan: () -> Unit = {
        bellNoticePhotoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchLabTeacherPhotoScan: () -> Unit = {
        labTeacherPhotoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchSpreadsheetPicker: () -> Unit = {
        spreadsheetPicker.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "text/csv",
                "text/comma-separated-values",
                "application/csv",
                "application/vnd.ms-excel",
                "*/*"
            )
        )
    }

    val launchLabTeacherSpreadsheetPicker: () -> Unit = {
        labTeacherSpreadsheetPicker.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "text/csv",
                "text/comma-separated-values",
                "application/csv",
                "application/vnd.ms-excel",
                "*/*"
            )
        )
    }

    val launchCustomBellChimePicker: () -> Unit = {
        val existingUri = appData.customChimeUri
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose bell chime")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
        }
        bellChimePicker.launch(intent)
    }

    val requestNotificationPermissionAction: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val openExactAlarmSettingsAction: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
            }.onFailure {
                viewModel.showMessage("Open Settings -> Apps -> Period Timer -> Alarms & reminders.")
            }
        }
    }

    val sharePlainTextAction: (String, String) -> Unit = { subject, content ->
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, content)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share class notes"))
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Back from secondary tabs returns to Now (only when main app shell is active)
    BackHandler(enabled = onboardingGateState is OnboardingGateState.Completed && selectedTab != AppTab.NOW) {
        viewModel.selectTab(AppTab.NOW)
    }

    val copyBackupAction: (Boolean) -> Unit = { shareAlso ->
        val json = viewModel.exportBackupJson()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Period Timer Backup", json))
        viewModel.dismissBackupNudge()
        if (shareAlso) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_SUBJECT, "Period Timer Backup")
                putExtra(Intent.EXTRA_TEXT, json)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share Period Timer backup"))
        } else {
            viewModel.showMessage("Backup JSON copied to clipboard.")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyHero)
    ) {
        when (val gate = onboardingGateState) {
            OnboardingGateState.Loading -> Unit

            is OnboardingGateState.ShowWizard -> {
            OnboardingWizardScreen(
                appData = appData,
                wizardState = onboardingWizardState,
                snackbarHostState = snackbarHostState,
                needsNotificationPermission = !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                needsExactAlarmPermission = !hasExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                isScanningTimetableImage = isScanningTimetableImage,
                isScanningBellImage = isScanningBellImage,
                isScanningLabTeacherImage = isScanningLabTeacherImage,
                lastImportResult = lastImportResult,
                onNextStep = viewModel::onboardingNextStep,
                onPrevStep = viewModel::onboardingPrevStep,
                onGoToStep = viewModel::onboardingGoToStep,
                onCloseRerun = viewModel::closeOnboardingRerun,
                onFinishSetup = viewModel::finishOnboardingSetup,
                onUpdateSettings = viewModel::updateSettings,
                onRequestNotificationPermission = requestNotificationPermissionAction,
                onOpenExactAlarmSettings = openExactAlarmSettingsAction,
                onPickCustomBellChime = launchCustomBellChimePicker,
                onPreviewBellChime = viewModel::previewBellChime,
                onPreviewSpokenAnnouncement = viewModel::previewSpokenAnnouncement,
                onScanTimetablePhoto = launchTimetablePhotoScan,
                onPickSpreadsheetFile = launchSpreadsheetPicker,
                onParseTimetableText = viewModel::parseTimetableText,
                onScanBellNoticePhoto = launchBellNoticePhotoScan,
                onParseBellNoticeText = viewModel::parseBellNoticeText,
                onConfirmCurrentBellSchedule = viewModel::confirmBellTimingsInOnboarding,
                onSaveBellSchedule = viewModel::saveBellSchedule,
                onCreateBellScheduleCopy = viewModel::createBellScheduleCopy,
                onDeleteBellSchedule = viewModel::deleteBellSchedule,
                onSetActiveBellSchedule = viewModel::setActiveBellSchedule,
                onToggleSnackBreak = viewModel::setSnackBreakEnabled,
                onToggleLabFreeEnabled = viewModel::setLabFreeEnabled,
                onUploadLabTeacherPhoto = launchLabTeacherPhotoScan,
                onUploadLabTeacherExcel = launchLabTeacherSpreadsheetPicker,
                onParseLabTeacherText = viewModel::parseLabTeacherTimetableText,
                onEditLabTeacherGrid = viewModel::openLabTeacherGridEditor,
                onShowMessage = viewModel::showMessage
            )
        }

        is OnboardingGateState.Finalizing -> {
            OnboardingLoadingScreen(state = gate)
        }

        OnboardingGateState.Completed -> {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 720.dp

                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                PeriodTimerTopHeader(
                    teacherName = appData.teacher,
                    dateText = ScheduleEngine.formatHeaderDate(now.toLocalDate()),
                    clockText = ScheduleEngine.formatCurrentClock(now.toLocalTime(), appData.h24)
                )
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    MinimizedDownloadBanner(
                        state = updateDownloadState,
                        onExpand = viewModel::expandApkDownload,
                        onInstall = viewModel::installDownloadedApk,
                        onCancel = viewModel::cancelApkDownload,
                        modifier = if (useNavRail) Modifier.navigationBarsPadding() else Modifier
                    )
                    if (!useNavRail) {
                        SchoolBellBottomBar(
                            selectedTab = selectedTab,
                            onSelectTab = viewModel::selectTab
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = tab == selectedTab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        AppTab.NOW -> NowScreen(
                            appData = appData,
                            liveState = liveState,
                            needsNotificationPermission = !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                            needsExactAlarmPermission = !hasExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                            showBackupNudge = showBackupNudge,
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onOpenExactAlarmSettings = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        context.startActivity(intent)
                                    }.onFailure {
                                        viewModel.showMessage("Open Settings -> Apps -> Period Timer -> Alarms & reminders.")
                                    }
                                }
                            },
                            onOpenNotesAndTopic = viewModel::openCurrentPeriodEditor,
                            onTapUpNextPeriod = { periodIdx ->
                                viewModel.openPeriodEditor(now.toLocalDate(), periodIdx)
                            },
                            onOpenWidgetView = onLaunchDeskMode,
                            onToggleMuteToday = viewModel::toggleMuteToday,
                            onCopyBackupFromNudge = { copyBackupAction(true) },
                            onDismissBackupNudge = viewModel::dismissBackupNudge,
                            onSelectActiveBellSchedule = viewModel::setActiveBellSchedule,
                            onOpenBellSettings = {
                                requestedSettingsGroup = SettingsGroup.BELL_TIMINGS
                                viewModel.selectTab(AppTab.SETTINGS)
                            },
                            liveLabStatus = liveLabStatus
                        )

                        AppTab.DAY -> DayScreen(
                            appData = appData,
                            selectedDate = selectedDayDate,
                            now = now,
                            onPrevDay = { viewModel.stepDay(-1) },
                            onNextDay = { viewModel.stepDay(1) },
                            onSelectDate = viewModel::selectDayDate,
                            onJumpToToday = viewModel::jumpToToday,
                            onToggleNoSchool = { viewModel.setNoSchoolDay(selectedDayDate, it) },
                            onSelectBellSchedule = { viewModel.assignBellScheduleForDate(selectedDayDate, it) },
                            onTapPeriod = { periodIdx -> viewModel.openPeriodEditor(selectedDayDate, periodIdx) },
                            onResetDayChanges = { viewModel.resetDayChanges(selectedDayDate) }
                        )

                        AppTab.WEEK -> WeekScreen(
                            appData = appData,
                            today = now.toLocalDate(),
                            isScanningTimetableImage = isScanningTimetableImage,
                            onTapCell = { dayNum, periodIdx ->
                                viewModel.openWeekCellEditor(dayNum, periodIdx)
                            },
                            onScanTimetablePhoto = launchTimetablePhotoScan,
                            onParseTimetableText = viewModel::parseTimetableText,
                            onResetWeeklyTimetable = viewModel::resetWeeklyTimetableToDefault
                        )

                        AppTab.NOTES -> NotesScreen(
                            appData = appData,
                            today = now.toLocalDate(),
                            onAddTopic = viewModel::addClassTopic,
                            onUpdateTopic = viewModel::updateClassTopic,
                            onDeleteTopic = viewModel::deleteClassTopic,
                            onDeleteSelectedTopics = viewModel::deleteSelectedClassTopics,
                            onHideGrade = viewModel::hideNoteGrade,
                            onUnhideGrade = viewModel::unhideNoteGrade,
                            onHideSection = viewModel::hideNoteSection,
                            onUnhideSection = viewModel::unhideNoteSection,
                            onHideSubject = viewModel::hideNoteSubject,
                            onUnhideSubject = viewModel::unhideNoteSubject,
                            onHideKey = viewModel::hideNoteKey,
                            onUnhideKey = viewModel::unhideNoteKey,
                            onUnhideAllNotes = viewModel::unhideAllNotes,
                            onSaveExportFile = { suggestedFileName, mimeType, bytes ->
                                saveBinaryExportAction(suggestedFileName, mimeType, bytes, "Class notes")
                            },
                            onShareExportFile = shareBinaryExportAction,
                            onShareNotesText = sharePlainTextAction,
                            draftState = draftState,
                            onAutoSaveAddDraft = viewModel::autoSaveAddNoteDraft,
                            onClearAddDraft = viewModel::clearAddNoteDraft,
                            onAutoSaveEditDraft = viewModel::autoSaveEditNoteDraft,
                            onClearEditDraft = viewModel::clearEditNoteDraft,
                            onSaveSyllabusTrack = viewModel::saveSyllabusTrack,
                            onDeleteSyllabusTrack = viewModel::deleteSyllabusTrack,
                            onAddSyllabusChapters = viewModel::addSyllabusChapters,
                            onToggleSyllabusChapterSection = viewModel::toggleSyllabusChapterSection,
                            onDeleteSyllabusChapter = viewModel::deleteSyllabusChapter
                        )

                        AppTab.SETTINGS -> SettingsScreen(
                            appData = appData,
                            lastImportResult = lastImportResult,
                            isScanningBellImage = isScanningBellImage,
                            pendingBellParse = pendingBellParse,
                            isScanningTimetableImage = isScanningTimetableImage,
                            onUpdateSettings = viewModel::updateSettings,
                            onSaveBellSchedule = viewModel::saveBellSchedule,
                            onCreateBellScheduleCopy = viewModel::createBellScheduleCopy,
                            onDeleteBellSchedule = viewModel::deleteBellSchedule,
                            onSetActiveBellSchedule = viewModel::setActiveBellSchedule,
                            onScanBellNoticePhoto = launchBellNoticePhotoScan,
                            onParseBellNoticeText = viewModel::parseBellNoticeText,
                            onApplyParsedBellSchedule = viewModel::applyParsedBellSchedule,
                            onDismissPendingBellParse = viewModel::dismissPendingBellParse,
                            onToggleSnackBreak = viewModel::setSnackBreakEnabled,
                            hasActiveBellPhoto = activePhotoSession?.target == PhotoScanTarget.BELL_NOTICE,
                            isRescanningBellPhoto = isScanningBellImage || isAiVisionScanning,
                            bellAiErrorBanner = aiVisionErrorBanner,
                            onDismissBellAiErrorBanner = viewModel::clearAiVisionErrorBanner,
                            onRotateAndRescanBellPhoto = { viewModel.rotateAndRescanActivePhoto(PhotoScanTarget.BELL_NOTICE) },
                            onOpenCropRotateBellPhoto = { viewModel.openCropForActivePhoto(PhotoScanTarget.BELL_NOTICE) },
                            onScanBellPhotoWithAiVision = { viewModel.rescanActivePhotoWithAiVision(PhotoScanTarget.BELL_NOTICE) },
                            onScanTimetablePhoto = launchTimetablePhotoScan,
                            onParseTimetableText = viewModel::parseTimetableText,
                            onAddHolidayRange = viewModel::addHolidayRange,
                            onRemoveHolidayRange = viewModel::removeHolidayRange,
                            onPickSpreadsheetFile = launchSpreadsheetPicker,
                            onSaveModularBackupZip = { selectedModules ->
                                runCatching {
                                    val bytes = viewModel.createModularBackupZipBytes(selectedModules)
                                    val fileName = ModularBackupArchiver.suggestedBackupZipFileName(LocalDate.now())
                                    saveBinaryExportAction(fileName, "application/zip", bytes, "Backup archive (.zip)")
                                }.onFailure { err ->
                                    viewModel.showMessage("Could not build backup: ${err.message}")
                                }
                            },
                            onShareModularBackupZip = { selectedModules ->
                                runCatching {
                                    val bytes = viewModel.createModularBackupZipBytes(selectedModules)
                                    val fileName = ModularBackupArchiver.suggestedBackupZipFileName(LocalDate.now())
                                    shareBinaryExportAction(fileName, "application/zip", "Period Timer Backup", bytes)
                                }.onFailure { err ->
                                    viewModel.showMessage("Could not build backup: ${err.message}")
                                }
                            },
                            onCopyAndShareBackup = copyBackupAction,
                            onRestoreBackupJson = viewModel::inspectBackupFromPastedJson,
                            onPickBackupFile = {
                                backupJsonPicker.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "application/json",
                                        "text/plain",
                                        "application/octet-stream",
                                        "*/*"
                                    )
                                )
                            },
                            autoBackupConfig = autoBackupConfig,
                            autoBackupFiles = autoBackupFiles,
                            isRunningAutoBackup = isRunningAutoBackup,
                            onToggleAutoBackupEnabled = viewModel::setAutoBackupEnabled,
                            onSelectAutoBackupFrequency = viewModel::setAutoBackupFrequency,
                            onToggleAutoBackupModule = viewModel::toggleAutoBackupModule,
                            onPickAutoBackupFolder = {
                                autoBackupFolderPicker.launch(null)
                            },
                            onClearAutoBackupFolder = {
                                viewModel.setAutoBackupCustomFolder(null, null)
                            },
                            onRunAutoBackupNow = viewModel::runAutoBackupNow,
                            onRestoreAutoBackup = viewModel::inspectAutoBackupForRestore,
                            onShareAutoBackup = { record ->
                                val bytes = viewModel.readAutoBackupBytes(record)
                                if (bytes != null && bytes.isNotEmpty()) {
                                    shareBinaryExportAction(
                                        record.fileName,
                                        "application/zip",
                                        "Period Timer Auto-Backup",
                                        bytes
                                    )
                                } else {
                                    viewModel.showMessage("Could not read auto-backup file.")
                                }
                            },
                            onDeleteAutoBackup = viewModel::deleteAutoBackup,
                            isScanningLabTeacherImage = isScanningLabTeacherImage,
                            onToggleLabFreeEnabled = viewModel::setLabFreeEnabled,
                            onSelectLabFreeRule = viewModel::setLabFreeRule,
                            onUploadLabTeacherPhoto = launchLabTeacherPhotoScan,
                            onUploadLabTeacherExcel = launchLabTeacherSpreadsheetPicker,
                            onParseLabTeacherText = viewModel::parseLabTeacherTimetableText,
                            onEditLabTeacherGrid = viewModel::openLabTeacherGridEditor,
                            onClearLabTeacherTimetable = viewModel::clearLabTeacherTimetable,
                            requestedExpandedGroup = requestedSettingsGroup,
                            onConsumeRequestedGroup = { requestedSettingsGroup = null },
                            isCheckingUpdate = isCheckingUpdate,
                            updateCheckResult = updateCheckResult,
                            onCheckForUpdate = viewModel::checkForGitHubUpdate,
                            onDownloadUpdateApk = { release ->
                                if (!release.apkDownloadUrl.isNullOrBlank()) {
                                    viewModel.startApkDownload(release)
                                } else if (release.htmlUrl.isNotBlank()) {
                                    openExternalUrlAction(release.htmlUrl)
                                }
                            },
                            onClearIgnoredUpdateTag = viewModel::clearIgnoredUpdateVersion,
                            onOpenExternalUrl = openExternalUrlAction,
                            onPickCustomBellChime = launchCustomBellChimePicker,
                            onPreviewBellChime = viewModel::previewBellChime,
                            onPreviewSpokenAnnouncement = viewModel::previewSpokenAnnouncement,
                            onRerunSetupGuide = viewModel::openOnboardingRerun,
                            onResetTimetable = viewModel::resetToOriginalTimetable,
                            onShowMessage = viewModel::showMessage
                        )
                    }

                    // Watermark on main screen: 10sp, 70% opacity, bottom right above the tab bar
                    if (selectedTab == AppTab.NOW) {
                        Text(
                            text = stringResource(R.string.watermark_credit),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 14.dp, bottom = 6.dp)
                                .alpha(0.7f)
                                .testTag("watermark_text")
                        )
                    }
                }
            }
        }
            }
        }
        }

        // Smooth branded launch splash overlay that fades out with a subtle bell scale once data is ready
        AnimatedVisibility(
            visible = onboardingGateState is OnboardingGateState.Loading,
            exit = fadeOut(
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            ) + scaleOut(
                targetScale = 1.08f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            val pulseTransition = rememberInfiniteTransition(label = "launch_bell_pulse")
            val bellScale by pulseTransition.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "launch_bell_scale"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NavyHero)
                    .testTag("launch_splash_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = BusYellow,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(76.dp)
                            .scale(bellScale)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = stringResource(R.string.app_name),
                                tint = NavyHero,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f)
                    )
                }
            }
        }
    }

    // Period edit bottom sheet
    editTarget?.let { target ->
        val dateIso = ScheduleEngine.isoDate(target.date)
        PeriodEditSheet(
            appData = appData,
            target = target,
            initialDraft = draftState.getPeriodDraft(dateIso, target.periodIndex),
            onAutoSaveDraft = { noteText, topicText ->
                viewModel.autoSavePeriodSheetDraft(target.date, target.periodIndex, noteText, topicText)
            },
            onClearDraft = {
                viewModel.clearPeriodSheetDraft(target.date, target.periodIndex)
            },
            onDismiss = viewModel::dismissPeriodEditor,
            onSave = { newText, permanent, note, newTopic ->
                viewModel.savePeriodEdit(target.date, target.periodIndex, newText, permanent, note, newTopic)
            },
            onMarkFree = { permanent, note ->
                viewModel.savePeriodEdit(target.date, target.periodIndex, "", permanent, note, "")
            },
            onSwapWith = { otherIdx, permanent ->
                viewModel.swapPeriods(target.date, target.periodIndex, otherIdx, permanent)
            },
            onUndoDayChange = {
                viewModel.undoDayPeriodChange(target.date, target.periodIndex)
            },
            onDone = { effectiveText, note, newTopic ->
                viewModel.saveNoteAndTopicDone(target.date, target.periodIndex, effectiveText, note, newTopic)
            }
        )
    }

    // Editable 6x8 weekly timetable preview dialog (from photo OCR, AI Vision, or pasted text)
    pendingTimetableParse?.let { parsed ->
        ParsedTimetableReviewDialog(
            result = parsed,
            onDismiss = viewModel::dismissPendingTimetableParse,
            onApply = { editedGrid, detectedTitle ->
                viewModel.applyScannedWeeklyTimetable(editedGrid, detectedTitle)
            },
            hasActivePhoto = activePhotoSession?.target == PhotoScanTarget.TIMETABLE,
            isRescanning = isScanningTimetableImage || isAiVisionScanning,
            inlineErrorMessage = aiVisionErrorBanner,
            onDismissInlineError = viewModel::clearAiVisionErrorBanner,
            onRotateAndRescan = { viewModel.rotateAndRescanActivePhoto(PhotoScanTarget.TIMETABLE) },
            onOpenCropRotate = { viewModel.openCropForActivePhoto(PhotoScanTarget.TIMETABLE) },
            onScanWithAiVision = { viewModel.rescanActivePhotoWithAiVision(PhotoScanTarget.TIMETABLE) }
        )
    }

    // Bell notice review dialog when scanning or pasting bell timings during Onboarding
    if (onboardingGateState is OnboardingGateState.ShowWizard) {
        pendingBellParse?.let { parsed ->
            ParsedBellReviewDialog(
                result = parsed,
                use24h = appData.h24,
                onDismiss = viewModel::dismissPendingBellParse,
                onSaveAndActivate = { name, slots ->
                    viewModel.applyParsedBellSchedule(name, slots, true)
                },
                onSavePresetOnly = { name, slots ->
                    viewModel.applyParsedBellSchedule(name, slots, false)
                },
                hasActivePhoto = activePhotoSession?.target == PhotoScanTarget.BELL_NOTICE,
                isRescanning = isScanningBellImage || isAiVisionScanning,
                inlineErrorMessage = aiVisionErrorBanner,
                onDismissInlineError = viewModel::clearAiVisionErrorBanner,
                onRotateAndRescan = { viewModel.rotateAndRescanActivePhoto(PhotoScanTarget.BELL_NOTICE) },
                onOpenCropRotate = { viewModel.openCropForActivePhoto(PhotoScanTarget.BELL_NOTICE) },
                onScanWithAiVision = { viewModel.rescanActivePhotoWithAiVision(PhotoScanTarget.BELL_NOTICE) },
                onToggleSnackBreak = viewModel::setSnackBreakEnabled
            )
        }
    }

    // Computer Lab Free — Review, Pick Rule & Compare Dialog (shown on every new teacher upload or edit)
    pendingLabTeacherParse?.let { parsed ->
        ComputerLabReviewCompareDialog(
            result = parsed,
            myTimetable = appData.tt,
            initialTeacherName = appData.labTeacherName,
            initialRule = LabFreeRule.fromId(appData.labFreeRule),
            onDismiss = viewModel::dismissPendingLabTeacherParse,
            onApply = { editedGrid, teacherName, selectedRule ->
                viewModel.applyLabTeacherComparison(editedGrid, teacherName, selectedRule)
            },
            hasActivePhoto = activePhotoSession?.target == PhotoScanTarget.LAB_TEACHER,
            isRescanning = isScanningLabTeacherImage || isAiVisionScanning,
            onRotateAndRescan = { viewModel.rotateAndRescanActivePhoto(PhotoScanTarget.LAB_TEACHER) },
            onOpenCropRotate = { viewModel.openCropForActivePhoto(PhotoScanTarget.LAB_TEACHER) },
            onScanWithAiVision = { viewModel.rescanActivePhotoWithAiVision(PhotoScanTarget.LAB_TEACHER) }
        )
    }

    // Quick Crop & Rotate screen (opens automatically on offline OCR failure or on demand from review dialogs)
    pendingPhotoCrop?.let { cropReq ->
        val offlineBusy = when (cropReq.target) {
            PhotoScanTarget.BELL_NOTICE -> isScanningBellImage
            PhotoScanTarget.TIMETABLE -> isScanningTimetableImage
            PhotoScanTarget.LAB_TEACHER -> isScanningLabTeacherImage
        }
        PhotoCropRotateDialog(
            uri = cropReq.uri,
            title = cropReq.target.cropDialogTitle,
            initialRotationDegrees = cropReq.initialRotationDegrees,
            initialCropRect = cropReq.initialCropRect,
            hintMessage = cropReq.hintMessage,
            isScanningOffline = offlineBusy,
            isScanningAi = isAiVisionScanning,
            onDismiss = viewModel::dismissPhotoCrop,
            onScanOffline = { rotDeg, cropRect ->
                viewModel.scanCroppedPhotoOffline(cropReq.target, cropReq.uri, rotDeg, cropRect)
            },
            onScanWithAiVision = { rotDeg, cropRect ->
                viewModel.scanPhotoWithAiVision(cropReq.target, cropReq.uri, rotDeg, cropRect)
            }
        )
    }

    // Selective Modular ZIP / JSON Backup Import Dialog
    pendingBackupImport?.let { archive ->
        SelectiveBackupImportDialog(
            archive = archive,
            onDismiss = viewModel::dismissPendingBackupImport,
            onConfirmImport = { selectedModules, notesMode ->
                viewModel.confirmSelectiveBackupImport(selectedModules, notesMode)
            }
        )
    }

    // Automatic or manual GitHub update popup (Download / Ignore / Later)
    pendingUpdatePrompt?.let { update ->
        UpdateAvailableDialog(
            update = update,
            onDownload = { release ->
                if (!release.apkDownloadUrl.isNullOrBlank()) {
                    viewModel.startApkDownload(release)
                } else {
                    viewModel.dismissUpdatePromptForSession()
                    if (release.htmlUrl.isNotBlank()) {
                        openExternalUrlAction(release.htmlUrl)
                    }
                }
            },
            onIgnoreVersion = viewModel::ignoreUpdateVersion,
            onRemindLater = viewModel::dismissUpdatePromptForSession
        )
    }

    // In-app APK download progress dialog (Progress bar, Install, Minimize, Cancel)
    ApkDownloadProgressDialog(
        state = updateDownloadState,
        onInstall = viewModel::installDownloadedApk,
        onMinimize = viewModel::minimizeApkDownload,
        onCancel = viewModel::cancelApkDownload,
        onRetry = viewModel::retryApkDownload,
        onOpenBrowser = openExternalUrlAction,
        onDismiss = viewModel::dismissUpdateDownload
    )
}

@Composable
private fun PeriodTimerTopHeader(
    teacherName: String,
    dateText: String,
    clockText: String
) {
    Surface(
        color = NavyHero,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = teacherName.ifBlank { "Period Timer" },
                        style = MaterialTheme.typography.titleLarge,
                        color = androidx.compose.ui.graphics.Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("header_teacher_title")
                    )
                    if (BuildConfig.UPDATE_CHANNEL.equals("debug", ignoreCase = true)) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BusYellow,
                            modifier = Modifier.testTag("header_debug_channel_badge")
                        ) {
                            Text(
                                text = "DEBUG",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = BusYellowDarkInk,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.testTag("header_date_text")
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f)
            ) {
                Text(
                    text = clockText,
                    style = TabularClockStyle,
                    color = BusYellow,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("header_clock_text")
                )
            }
        }
    }
}

/**
 * Custom School Bell bottom tab bar featuring a crisp bus-yellow underline on the active tab
 * and proper WindowInsets.navigationBars safe padding.
 */
@Composable
private fun SchoolBellBottomBar(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 6.dp)
                        .testTag("tab_${tab.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = tabIcon(tab, selected),
                        contentDescription = tab.label,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(26.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) BusYellow else androidx.compose.ui.graphics.Color.Transparent)
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean): ImageVector = when (tab) {
    AppTab.NOW -> if (selected) Icons.Filled.Schedule else Icons.Outlined.Schedule
    AppTab.DAY -> if (selected) Icons.Filled.Today else Icons.Outlined.Today
    AppTab.WEEK -> if (selected) Icons.Filled.CalendarViewWeek else Icons.Outlined.CalendarViewWeek
    AppTab.NOTES -> if (selected) Icons.AutoMirrored.Filled.MenuBook else Icons.AutoMirrored.Outlined.MenuBook
    AppTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
}

private fun resolveTreeFolderLabel(uri: Uri): String {
    val raw = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        ?: uri.lastPathSegment
        ?: "Selected folder"
    return raw.substringAfter(':').ifBlank { raw }
}
