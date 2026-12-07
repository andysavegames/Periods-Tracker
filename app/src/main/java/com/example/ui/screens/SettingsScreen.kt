package com.example.ui.screens

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.alerts.BellChimeStyle
import com.example.data.AutoBackupConfig
import com.example.data.AutoBackupFrequency
import com.example.data.AutoBackupRecord
import com.example.domain.BackupModule
import com.example.domain.BellNoticeParseResult
import com.example.domain.ComputerLabComparator
import com.example.domain.GitHubReleaseInfo
import com.example.domain.LabFreeRule
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImportResult
import com.example.domain.UpdateCheckResult
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.ui.components.AddHolidayRangeDialog
import com.example.ui.components.AppUpdatesCard
import com.example.ui.components.AutoBackupCard
import com.example.ui.components.BellScheduleEditorCard
import com.example.ui.components.ComputerLabSettingsCard
import com.example.ui.components.CreateModularBackupDialog
import com.example.ui.components.ParsedBellReviewDialog
import com.example.ui.components.PasteTimetableTextDialog
import com.example.ui.components.RestoreBackupDialog
import com.example.ui.components.WeeklyLabMatchesDialog
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.NavyHero
import com.example.widget.PeriodWidgetMediumProvider
import com.example.widget.PeriodWidgetSmallProvider
import java.time.LocalDate

enum class SettingsGroup {
    PROFILE_APPEARANCE,
    ALERTS_LOCKSCREEN,
    BELL_TIMINGS,
    TIMETABLE_HOLIDAYS,
    COMPUTER_LAB,
    BACKUP_RESET,
    APP_UPDATES
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    appData: AppData,
    lastImportResult: SpreadsheetImportResult?,
    isScanningBellImage: Boolean,
    pendingBellParse: BellNoticeParseResult?,
    isScanningTimetableImage: Boolean,
    onUpdateSettings: ((AppData) -> AppData) -> Unit,
    onSaveBellSchedule: (String?, List<BellSlot>) -> Unit,
    onCreateBellScheduleCopy: (String, List<BellSlot>) -> Unit,
    onDeleteBellSchedule: (String) -> Unit,
    onSetActiveBellSchedule: (String?) -> Unit,
    onScanBellNoticePhoto: () -> Unit,
    onParseBellNoticeText: (String) -> Unit,
    onApplyParsedBellSchedule: (String?, List<BellSlot>, Boolean) -> Unit,
    onDismissPendingBellParse: () -> Unit,
    onToggleSnackBreak: ((Boolean) -> Unit)? = null,
    hasActiveBellPhoto: Boolean = false,
    isRescanningBellPhoto: Boolean = false,
    bellAiErrorBanner: String? = null,
    onDismissBellAiErrorBanner: (() -> Unit)? = null,
    onRotateAndRescanBellPhoto: (() -> Unit)? = null,
    onOpenCropRotateBellPhoto: (() -> Unit)? = null,
    onScanBellPhotoWithAiVision: (() -> Unit)? = null,
    onScanTimetablePhoto: () -> Unit,
    onParseTimetableText: (String) -> Unit,
    onAddHolidayRange: (String, LocalDate, LocalDate) -> Unit,
    onRemoveHolidayRange: (Int) -> Unit,
    onPickSpreadsheetFile: () -> Unit,
    onSaveModularBackupZip: (Set<BackupModule>) -> Unit,
    onShareModularBackupZip: (Set<BackupModule>) -> Unit,
    onCopyAndShareBackup: (shareAlso: Boolean) -> Unit,
    onRestoreBackupJson: (String) -> Unit,
    onPickBackupFile: () -> Unit,
    autoBackupConfig: AutoBackupConfig = AutoBackupConfig(),
    autoBackupFiles: List<AutoBackupRecord> = emptyList(),
    isRunningAutoBackup: Boolean = false,
    onToggleAutoBackupEnabled: (Boolean) -> Unit = {},
    onSelectAutoBackupFrequency: (AutoBackupFrequency) -> Unit = {},
    onToggleAutoBackupModule: (BackupModule) -> Unit = {},
    onPickAutoBackupFolder: () -> Unit = {},
    onClearAutoBackupFolder: () -> Unit = {},
    onRunAutoBackupNow: () -> Unit = {},
    onRestoreAutoBackup: (AutoBackupRecord) -> Unit = {},
    onShareAutoBackup: (AutoBackupRecord) -> Unit = {},
    onDeleteAutoBackup: (AutoBackupRecord) -> Unit = {},
    isScanningLabTeacherImage: Boolean = false,
    onToggleLabFreeEnabled: (Boolean) -> Unit = {},
    onSelectLabFreeRule: (LabFreeRule) -> Unit = {},
    onUploadLabTeacherPhoto: () -> Unit = {},
    onUploadLabTeacherExcel: () -> Unit = {},
    onParseLabTeacherText: (String) -> Unit = {},
    onEditLabTeacherGrid: () -> Unit = {},
    onClearLabTeacherTimetable: () -> Unit = {},
    requestedExpandedGroup: SettingsGroup? = null,
    onConsumeRequestedGroup: () -> Unit = {},
    isCheckingUpdate: Boolean = false,
    updateCheckResult: UpdateCheckResult? = null,
    onCheckForUpdate: (String) -> Unit = {},
    onDownloadUpdateApk: (GitHubReleaseInfo) -> Unit = {},
    onClearIgnoredUpdateTag: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onPickCustomBellChime: () -> Unit = {},
    onPreviewBellChime: () -> Unit = {},
    onPreviewSpokenAnnouncement: () -> Unit = {},
    onRerunSetupGuide: () -> Unit = {},
    onResetTimetable: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var expandedGroup by rememberSaveable { mutableStateOf<SettingsGroup?>(null) }
    var teacherDraft by remember(appData.teacher) { mutableStateOf(appData.teacher) }
    var showAddHolidayDialog by remember { mutableStateOf(false) }
    var showCreateBackupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showPasteTimetableDialog by remember { mutableStateOf(false) }
    var showPasteLabTextDialog by remember { mutableStateOf(false) }
    var showWeeklyLabMatchesDialog by remember { mutableStateOf(false) }
    var showLockScreenGuide by remember { mutableStateOf(false) }
    var resetArmed by remember { mutableStateOf(false) }

    LaunchedEffect(requestedExpandedGroup) {
        if (requestedExpandedGroup != null) {
            expandedGroup = requestedExpandedGroup
            onConsumeRequestedGroup()
        }
    }

    val toggleGroup: (SettingsGroup) -> Unit = { group ->
        val next = if (expandedGroup == group) null else group
        expandedGroup = next
        if (next != SettingsGroup.BACKUP_RESET) {
            resetArmed = false
        }
    }

    // Concise live summaries shown on collapsed dropdown headers
    val themeLabel = when (appData.theme) {
        "light" -> "Light"
        "dark" -> "Dark"
        else -> "Match phone"
    }
    val profileSummary = "${appData.teacher.ifBlank { "Period Timer" }}  •  Theme: $themeLabel"

    val alertsSummary = buildString {
        append(if (appData.notif) "Alerts on" else "Alerts off")
        if (appData.voiceAnnounce) append("  •  Voice on")
        append("  •  ")
        append(if (appData.h24) "24-hour" else "12-hour")
        append("  •  Lock screen ")
        append(
            when {
                !appData.ongoing -> "off"
                appData.ongoingSchoolHoursOnly -> "school hours"
                else -> "always on"
            }
        )
    }

    val activeGlobalBell = ScheduleEngine.effectiveActiveProfileName(appData)
    val activeBellLabel = activeGlobalBell ?: ScheduleEngine.defaultScheduleDisplayName(appData)
    val activeBellSlots = remember(appData, activeGlobalBell) {
        if (activeGlobalBell == null) appData.bells else appData.prof[activeGlobalBell].orEmpty().ifEmpty { appData.bells }
    }
    val activeBellSpan = remember(activeBellSlots, appData.h24) {
        ScheduleEngine.scheduleTimeSpanLabel(activeBellSlots, appData.h24)
    }
    val bellSummary = if (activeBellSpan.isNotEmpty()) "$activeBellLabel  •  $activeBellSpan" else activeBellLabel

    val timetableSummary = if (appData.hr.isEmpty()) {
        "Scan photo, paste, or import  •  No holidays"
    } else {
        val plural = if (appData.hr.size == 1) "holiday" else "holidays"
        "Scan photo, paste, or import  •  ${appData.hr.size} $plural"
    }

    val hasLabTimetable = remember(appData.labTeacherTt) {
        ComputerLabComparator.hasUploadedTimetable(appData.labTeacherTt)
    }
    val labSummary = when {
        !appData.labFreeEnabled -> "Off  •  Compare another teacher's timetable"
        hasLabTimetable -> {
            val teacherLabel = appData.labTeacherName.ifBlank { "Other teacher" }
            "On  •  Comparing with $teacherLabel"
        }
        else -> "On  •  Upload another teacher's photo"
    }

    val backupSummary = if (autoBackupConfig.enabled) {
        "ZIP backup & restore  •  Auto: ${autoBackupConfig.frequency.label}"
    } else {
        "ZIP backup, restore, auto-backup & reset"
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Tap a category to view its options",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )

            // 1. Teacher & Appearance
            SettingsAccordionSection(
                title = "Teacher & Appearance",
                summary = profileSummary,
                icon = Icons.Default.Person,
                expanded = expandedGroup == SettingsGroup.PROFILE_APPEARANCE,
                testTag = "settings_group_profile_appearance",
                onToggle = { toggleGroup(SettingsGroup.PROFILE_APPEARANCE) }
            ) {
                OutlinedTextField(
                    value = teacherDraft,
                    onValueChange = {
                        teacherDraft = it
                        onUpdateSettings { current -> current.copy(teacher = it) }
                    },
                    label = { Text("Teacher name (shown in header)") },
                    placeholder = { Text("Default: Period Timer") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_teacher_input")
                )

                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Match phone", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
                        FilterChip(
                            selected = appData.theme == key,
                            onClick = { onUpdateSettings { it.copy(theme = key) } },
                            label = { Text(label) },
                            modifier = Modifier.testTag("theme_chip_$key")
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "Setup Guide",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Starting a new school year? Re-open the step-by-step setup wizard to update your name, timetable, bell timings, and lab settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onRerunSetupGuide,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_rerun_setup_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Re-run Setup Guide", fontWeight = FontWeight.SemiBold)
                }
            }

            // 2. Alerts, Clock & Lock Screen
            SettingsAccordionSection(
                title = "Alerts, Clock & Lock Screen",
                summary = alertsSummary,
                icon = Icons.Default.NotificationsActive,
                expanded = expandedGroup == SettingsGroup.ALERTS_LOCKSCREEN,
                testTag = "settings_group_alerts_lockscreen",
                onToggle = { toggleGroup(SettingsGroup.ALERTS_LOCKSCREEN) }
            ) {
                SettingSwitchRow(
                    title = "Period alerts",
                    subtitle = "Alert at slot starts & before periods end even when closed",
                    checked = appData.notif,
                    testTag = "settings_alerts_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(notif = enabled) } }
                )

                Text(
                    text = "Warn before period ends",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 2 to "2 min", 5 to "5 min", 10 to "10 min").forEach { (mins, label) ->
                        FilterChip(
                            selected = appData.lead == mins,
                            onClick = { onUpdateSettings { it.copy(lead = mins) } },
                            label = { Text(label) },
                            modifier = Modifier.testTag("lead_chip_$mins")
                        )
                    }
                }

                SettingSwitchRow(
                    title = "Sound with bell alerts",
                    subtitle = "Play chosen bell chime with vibration (off = vibrate only)",
                    checked = appData.snd,
                    testTag = "settings_beep_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(snd = enabled) } }
                )

                val selectedChime = BellChimeStyle.fromId(appData.chimeStyle)
                Text(
                    text = "Bell chime style",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BellChimeStyle.entries.forEach { style ->
                        FilterChip(
                            selected = selectedChime == style,
                            onClick = {
                                onUpdateSettings { it.copy(snd = true, chimeStyle = style.id) }
                                if (style == BellChimeStyle.CUSTOM && appData.customChimeUri.isBlank()) {
                                    onPickCustomBellChime()
                                }
                            },
                            label = { Text(style.label) },
                            modifier = Modifier.testTag("chime_chip_${style.id}")
                        )
                    }
                }
                Text(
                    text = if (selectedChime == BellChimeStyle.CUSTOM && appData.customChimeTitle.isNotBlank()) {
                        "Selected phone tone: ${appData.customChimeTitle}"
                    } else {
                        selectedChime.description
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (selectedChime == BellChimeStyle.CUSTOM) {
                        OutlinedButton(
                            onClick = onPickCustomBellChime,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_pick_chime_button")
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick phone tone")
                        }
                    }
                    OutlinedButton(
                        onClick = onPreviewBellChime,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_test_chime_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test chime")
                    }
                }

                SettingSwitchRow(
                    title = "Spoken bell announcements",
                    subtitle = "Speak the period, subject, and class aloud offline using Android Text-to-Speech",
                    checked = appData.voiceAnnounce,
                    testTag = "settings_voice_announce_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(voiceAnnounce = enabled) } }
                )

                OutlinedButton(
                    onClick = onPreviewSpokenAnnouncement,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_test_voice_button")
                ) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test voice announcement")
                }

                SettingSwitchRow(
                    title = "24-hour clock",
                    subtitle = "Display times as 13:20 instead of 1:20 PM",
                    checked = appData.h24,
                    testTag = "settings_24h_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(h24 = enabled) } }
                )

                HorizontalDivider()

                SettingsSubsectionHeader("Lock Screen & Widgets")

                SettingSwitchRow(
                    title = "Live lock-screen notification",
                    subtitle = "Shows current period, ticking countdown, Desk View, Note/Topic & Mute Today directly on your lock screen",
                    checked = appData.ongoing,
                    testTag = "settings_ongoing_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(ongoing = enabled) } }
                )

                AnimatedVisibility(visible = appData.ongoing) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingSwitchRow(
                            title = "School hours only (Battery saver)",
                            subtitle = "Automatically appear in notifications when school starts and disappear when school is over, on Sundays, and on holidays",
                            checked = appData.ongoingSchoolHoursOnly,
                            testTag = "settings_ongoing_school_hours_switch",
                            onCheckedChange = { schoolHoursOnly ->
                                onUpdateSettings { it.copy(ongoingSchoolHoursOnly = schoolHoursOnly) }
                            }
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BatterySaver,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Battery Optimization Active",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                Text(
                                    text = if (appData.ongoingSchoolHoursOnly) {
                                        "Zero background polling when closed. Notification wakes automatically at your first bell and clears automatically when school ends."
                                    } else {
                                        "24/7 lock-screen mode is active. Turn on \"School hours only\" above to hide the notification overnight and save extra battery."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                OutlinedButton(
                                    onClick = {
                                        val launched = runCatching {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            } else {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                        data = Uri.parse("package:${context.packageName}")
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }
                                        }.isSuccess
                                        if (!launched) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                        data = Uri.parse("package:${context.packageName}")
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }.onFailure {
                                                onShowMessage("Open Android Settings → Apps → Period Timer → Battery to check battery settings.")
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_android_battery_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BatterySaver,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Android battery settings")
                                }
                            }
                        }
                    }
                }

                SettingSwitchRow(
                    title = "Desk Mode over lock screen",
                    subtitle = "Allow full-screen Widget View to open read-only over the lock screen without unlocking",
                    checked = appData.deskLock,
                    testTag = "settings_desk_lock_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(deskLock = enabled) } }
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            requestPinWidget(
                                context = context,
                                providerClass = PeriodWidgetSmallProvider::class.java,
                                onFeedback = onShowMessage
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pin_small_widget_button")
                    ) {
                        Icon(Icons.Default.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add 2x1")
                    }

                    OutlinedButton(
                        onClick = {
                            requestPinWidget(
                                context = context,
                                providerClass = PeriodWidgetMediumProvider::class.java,
                                onFeedback = onShowMessage
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pin_medium_widget_button")
                    ) {
                        Icon(Icons.Default.Widgets, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add 4x2")
                    }
                }

                TextButton(
                    onClick = { showLockScreenGuide = !showLockScreenGuide },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lock_screen_guide_toggle")
                ) {
                    Icon(Icons.Default.LockClock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("How to place Period Timer on your Lock Screen", modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = if (showLockScreenGuide) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showLockScreenGuide) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "1. Works on every phone: Keep \"Live lock-screen notification\" ON above and ensure Lock Screen notifications are set to \"Show all content\" in Android Settings.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "2. Supported Lock Screen Widget devices (Android 15/16+, tablets, Samsung Good Lock / LockStar): Long-press your lock screen or open Lock Screen customization, tap Add Widget, and pick Period Timer (2x1 or 4x2).",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "3. Desk Mode: Tap \"Desk View\" on the lock-screen notification to open the huge keep-awake timer without unlocking.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // 3. Bell Timings
            SettingsAccordionSection(
                title = "Bell Timings",
                summary = bellSummary,
                icon = Icons.Default.Schedule,
                expanded = expandedGroup == SettingsGroup.BELL_TIMINGS,
                testTag = "settings_group_bell_timings",
                onToggle = { toggleGroup(SettingsGroup.BELL_TIMINGS) }
            ) {
                BellScheduleEditorCard(
                    appData = appData,
                    isScanningImage = isScanningBellImage,
                    onSaveSchedule = onSaveBellSchedule,
                    onCreateScheduleCopy = onCreateBellScheduleCopy,
                    onDeleteSchedule = onDeleteBellSchedule,
                    onSetActiveSchedule = onSetActiveBellSchedule,
                    onScanNoticePhoto = onScanBellNoticePhoto,
                    onPasteTimingText = onParseBellNoticeText,
                    onValidationError = onShowMessage,
                    embedded = true,
                    onToggleSnackBreak = onToggleSnackBreak
                )
            }

            // 4. Timetable & Holidays
            SettingsAccordionSection(
                title = "Timetable & Holidays",
                summary = timetableSummary,
                icon = Icons.Default.CalendarMonth,
                expanded = expandedGroup == SettingsGroup.TIMETABLE_HOLIDAYS,
                testTag = "settings_group_timetable_holidays",
                onToggle = { toggleGroup(SettingsGroup.TIMETABLE_HOLIDAYS) }
            ) {
                SettingsSubsectionHeader("Update weekly timetable")
                Text(
                    text = "Scan a printed Mon–Sat timetable photo offline (upright or rotated), paste timetable text, or import a .xlsx / .csv file. Always lets you review & edit cells while keeping your class notes, bells, and holidays safe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onScanTimetablePhoto,
                        enabled = !isScanningTimetableImage,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NavyHero,
                            contentColor = androidx.compose.ui.graphics.Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_scan_timetable_photo_button")
                    ) {
                        if (isScanningTimetableImage) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = BusYellow,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.DocumentScanner,
                                contentDescription = null,
                                tint = BusYellow,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isScanningTimetableImage) "Scanning…" else "Scan photo",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = { showPasteTimetableDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_paste_timetable_text_button")
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste text")
                    }
                }

                Button(
                    onClick = onPickSpreadsheetFile,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_spreadsheet_button")
                ) {
                    Icon(Icons.Default.FileUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import .xlsx or .csv", fontWeight = FontWeight.Bold)
                }

                lastImportResult?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (res.success) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = res.summaryMessage(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (res.success) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                HorizontalDivider()

                SettingsSubsectionHeader("Holidays")
                if (appData.hr.isEmpty()) {
                    Text(
                        text = "No holiday ranges added. Dates inside a range automatically become no-school days and skip alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    appData.hr.forEachIndexed { idx, range ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = range.n,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${range.a} to ${range.b}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveHolidayRange(idx) },
                                modifier = Modifier.testTag("remove_holiday_$idx")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.cd_delete_item),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        if (idx < appData.hr.lastIndex) HorizontalDivider()
                    }
                }

                OutlinedButton(
                    onClick = { showAddHolidayDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("add_holiday_range_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add holiday range")
                }
            }

            // 5. Computer Lab Free
            SettingsAccordionSection(
                title = "Computer Lab Free",
                summary = labSummary,
                icon = Icons.Default.Computer,
                badgeText = if (appData.labFreeEnabled) "ON" else null,
                expanded = expandedGroup == SettingsGroup.COMPUTER_LAB,
                testTag = "settings_group_computer_lab",
                onToggle = { toggleGroup(SettingsGroup.COMPUTER_LAB) }
            ) {
                ComputerLabSettingsCard(
                    appData = appData,
                    isScanningPhoto = isScanningLabTeacherImage,
                    onToggleEnabled = onToggleLabFreeEnabled,
                    onSelectRule = onSelectLabFreeRule,
                    onUploadTeacherPhoto = onUploadLabTeacherPhoto,
                    onUploadTeacherExcel = onUploadLabTeacherExcel,
                    onOpenPasteText = { showPasteLabTextDialog = true },
                    onEditSavedGrid = onEditLabTeacherGrid,
                    onViewWeeklyMatches = { showWeeklyLabMatchesDialog = true },
                    onClearTeacherTimetable = onClearLabTeacherTimetable,
                    embedded = true
                )
            }

            // 6. Backup, Auto-Backup & Reset
            SettingsAccordionSection(
                title = "Backup, Auto-Backup & Reset",
                summary = backupSummary,
                icon = Icons.Default.FolderZip,
                badgeText = if (autoBackupConfig.enabled) autoBackupConfig.frequency.label else null,
                expanded = expandedGroup == SettingsGroup.BACKUP_RESET,
                testTag = "settings_group_backup_reset",
                onToggle = { toggleGroup(SettingsGroup.BACKUP_RESET) }
            ) {
                SettingsSubsectionHeader("Manual Backup & Restore")
                Text(
                    text = "Export chosen categories (Bell timings, Timetable, Teaching notes, Holidays & settings) into one portable .zip file, and selectively import only what you need.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { showCreateBackupDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_create_zip_backup_button")
                ) {
                    Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Create Backup (.zip)", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onPickBackupFile,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_import_zip_backup_button")
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import Backup (.zip / .json)", fontWeight = FontWeight.SemiBold)
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { onCopyAndShareBackup(false) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_backup_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy JSON")
                    }

                    OutlinedButton(
                        onClick = { showRestoreDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("restore_backup_button")
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste JSON")
                    }
                }

                HorizontalDivider()

                AutoBackupCard(
                    config = autoBackupConfig,
                    savedBackups = autoBackupFiles,
                    isRunning = isRunningAutoBackup,
                    use24h = appData.h24,
                    onToggleEnabled = onToggleAutoBackupEnabled,
                    onSelectFrequency = onSelectAutoBackupFrequency,
                    onToggleModule = onToggleAutoBackupModule,
                    onPickCustomFolder = onPickAutoBackupFolder,
                    onClearCustomFolder = onClearAutoBackupFolder,
                    onRunBackupNow = onRunAutoBackupNow,
                    onRestoreBackup = onRestoreAutoBackup,
                    onShareBackup = onShareAutoBackup,
                    onDeleteBackup = onDeleteAutoBackup,
                    embedded = true
                )

                HorizontalDivider()

                SettingsSubsectionHeader("Reset")
                Button(
                    onClick = {
                        if (!resetArmed) {
                            resetArmed = true
                            onShowMessage("Tap again to confirm resetting to the original timetable.")
                        } else {
                            resetArmed = false
                            onResetTimetable()
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (resetArmed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (resetArmed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reset_timetable_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (resetArmed) "Tap again to confirm reset" else "Reset to original timetable",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 7. App Updates
            val updatesSummary = when (updateCheckResult) {
                is UpdateCheckResult.UpdateAvailable -> "New version ${updateCheckResult.release.tagName} available"
                is UpdateCheckResult.UpToDate -> "Up to date  •  v${BuildConfig.VERSION_NAME}"
                else -> "v${BuildConfig.VERSION_NAME}  •  Check for updates"
            }
            SettingsAccordionSection(
                title = "App Updates",
                summary = updatesSummary,
                icon = Icons.Default.SystemUpdate,
                badgeText = if (updateCheckResult is UpdateCheckResult.UpdateAvailable) "NEW" else null,
                expanded = expandedGroup == SettingsGroup.APP_UPDATES,
                testTag = "settings_group_app_updates",
                onToggle = { toggleGroup(SettingsGroup.APP_UPDATES) }
            ) {
                AppUpdatesCard(
                    autoCheckUpdates = appData.autoCheckUpdates,
                    ignoredUpdateTag = appData.ignoredUpdateTag,
                    isChecking = isCheckingUpdate,
                    updateResult = updateCheckResult,
                    onToggleAutoCheck = { enabled ->
                        onUpdateSettings { it.copy(autoCheckUpdates = enabled) }
                    },
                    onClearIgnoredTag = onClearIgnoredUpdateTag,
                    onCheckForUpdate = onCheckForUpdate,
                    onDownloadApk = onDownloadUpdateApk
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showAddHolidayDialog) {
        AddHolidayRangeDialog(
            onDismiss = { showAddHolidayDialog = false },
            onAdd = onAddHolidayRange
        )
    }

    if (showCreateBackupDialog) {
        CreateModularBackupDialog(
            appData = appData,
            onDismiss = { showCreateBackupDialog = false },
            onSaveZip = { modules ->
                showCreateBackupDialog = false
                onSaveModularBackupZip(modules)
            },
            onShareZip = { modules ->
                showCreateBackupDialog = false
                onShareModularBackupZip(modules)
            }
        )
    }

    if (showRestoreDialog) {
        RestoreBackupDialog(
            onDismiss = { showRestoreDialog = false },
            onRestorePastedJson = onRestoreBackupJson,
            onPickJsonFile = onPickBackupFile
        )
    }

    if (showPasteTimetableDialog) {
        PasteTimetableTextDialog(
            onDismiss = { showPasteTimetableDialog = false },
            onParse = { raw ->
                showPasteTimetableDialog = false
                onParseTimetableText(raw)
            }
        )
    }

    if (showPasteLabTextDialog) {
        PasteTimetableTextDialog(
            onDismiss = { showPasteLabTextDialog = false },
            onParse = { raw ->
                showPasteLabTextDialog = false
                onParseLabTeacherText(raw)
            }
        )
    }

    if (showWeeklyLabMatchesDialog) {
        val activeRule = LabFreeRule.fromId(appData.labFreeRule)
        val summary = remember(appData.tt, appData.labTeacherTt, activeRule) {
            ComputerLabComparator.computeWeeklyComparison(appData.tt, appData.labTeacherTt, activeRule)
        }
        WeeklyLabMatchesDialog(
            teacherLabel = appData.labTeacherName,
            rule = activeRule,
            summary = summary,
            onDismiss = { showWeeklyLabMatchesDialog = false }
        )
    }

    pendingBellParse?.let { parsed ->
        ParsedBellReviewDialog(
            result = parsed,
            use24h = appData.h24,
            onDismiss = onDismissPendingBellParse,
            onSaveAndActivate = { name, slots ->
                onApplyParsedBellSchedule(name, slots, true)
            },
            onSavePresetOnly = { name, slots ->
                onApplyParsedBellSchedule(name, slots, false)
            },
            hasActivePhoto = hasActiveBellPhoto,
            isRescanning = isRescanningBellPhoto,
            inlineErrorMessage = bellAiErrorBanner,
            onDismissInlineError = onDismissBellAiErrorBanner,
            onRotateAndRescan = onRotateAndRescanBellPhoto,
            onOpenCropRotate = onOpenCropRotateBellPhoto,
            onScanWithAiVision = onScanBellPhotoWithAiVision,
            onToggleSnackBreak = onToggleSnackBreak
        )
    }
}

@Composable
private fun SettingsAccordionSection(
    title: String,
    summary: String,
    icon: ImageVector,
    expanded: Boolean,
    testTag: String,
    badgeText: String? = null,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = 420f),
        label = "settings_chevron_$testTag"
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (expanded) 2.dp else 1.dp),
        border = if (expanded) {
            BorderStroke(1.dp, BusYellow.copy(alpha = 0.75f))
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (expanded) BusYellow else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (expanded) BusYellowDarkInk else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!badgeText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BusYellow
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BusYellowDarkInk,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(chevronRotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = spring(stiffness = 380f)) + fadeIn(),
                exit = shrinkVertically(animationSpec = spring(stiffness = 380f)) + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSubsectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun requestPinWidget(
    context: android.content.Context,
    providerClass: Class<*>,
    onFeedback: (String) -> Unit
) {
    val manager = AppWidgetManager.getInstance(context)
    if (manager.isRequestPinAppWidgetSupported) {
        val provider = ComponentName(context, providerClass)
        val ok = manager.requestPinAppWidget(provider, null, null)
        if (!ok) {
            onFeedback("Long-press your Home Screen -> Widgets -> Period Timer to add it.")
        }
    } else {
        onFeedback("Your launcher requires adding widgets manually: long-press Home Screen -> Widgets -> Period Timer.")
    }
}
