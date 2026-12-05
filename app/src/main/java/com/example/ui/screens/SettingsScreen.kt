package com.example.ui.screens

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AutoBackupConfig
import com.example.data.AutoBackupFrequency
import com.example.data.AutoBackupRecord
import com.example.domain.BackupModule
import com.example.domain.BellNoticeParseResult
import com.example.domain.ComputerLabComparator
import com.example.domain.LabFreeRule
import com.example.domain.SpreadsheetImportResult
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.ui.components.AddHolidayRangeDialog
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
    onParseLabTeacherText: (String) -> Unit = {},
    onEditLabTeacherGrid: () -> Unit = {},
    onClearLabTeacherTimetable: () -> Unit = {},
    onResetTimetable: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var teacherDraft by remember(appData.teacher) { mutableStateOf(appData.teacher) }
    var showAddHolidayDialog by remember { mutableStateOf(false) }
    var showCreateBackupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showPasteTimetableDialog by remember { mutableStateOf(false) }
    var showPasteLabTextDialog by remember { mutableStateOf(false) }
    var showWeeklyLabMatchesDialog by remember { mutableStateOf(false) }
    var showLockScreenGuide by remember { mutableStateOf(false) }
    var resetArmed by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Profile & Theme
            SettingsSectionCard(title = "Teacher & Appearance") {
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
            }

            // 2. Alerts & Clock
            SettingsSectionCard(title = "Alerts & Clock") {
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
                    title = "Beep with alerts",
                    subtitle = "Play default notification sound with vibration (off = vibrate only)",
                    checked = appData.snd,
                    testTag = "settings_beep_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(snd = enabled) } }
                )

                SettingSwitchRow(
                    title = "24-hour clock",
                    subtitle = "Display times as 13:20 instead of 1:20 PM",
                    checked = appData.h24,
                    testTag = "settings_24h_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(h24 = enabled) } }
                )
            }

            // 3. Lock Screen & Widgets
            SettingsSectionCard(title = "Lock Screen & Widgets") {
                SettingSwitchRow(
                    title = "Live lock-screen notification",
                    subtitle = "Shows current period, ticking countdown, Desk View, Note/Topic & Mute Today directly on your lock screen",
                    checked = appData.ongoing,
                    testTag = "settings_ongoing_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(ongoing = enabled) } }
                )

                SettingSwitchRow(
                    title = "Desk Mode over lock screen",
                    subtitle = "Allow full-screen Widget View to open read-only over the lock screen without unlocking",
                    checked = appData.deskLock,
                    testTag = "settings_desk_lock_switch",
                    onCheckedChange = { enabled -> onUpdateSettings { it.copy(deskLock = enabled) } }
                )

                HorizontalDivider()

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

            // 4. Bell time editor
            BellScheduleEditorCard(
                appData = appData,
                isScanningImage = isScanningBellImage,
                onSaveSchedule = onSaveBellSchedule,
                onCreateScheduleCopy = onCreateBellScheduleCopy,
                onDeleteSchedule = onDeleteBellSchedule,
                onSetActiveSchedule = onSetActiveBellSchedule,
                onScanNoticePhoto = onScanBellNoticePhoto,
                onPasteTimingText = onParseBellNoticeText,
                onValidationError = onShowMessage
            )

            // 5. Holiday ranges
            SettingsSectionCard(title = "Holidays") {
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

            // 6. Update weekly timetable (Photo OCR, Paste text, or Excel / CSV)
            SettingsSectionCard(title = "Update weekly timetable") {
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
            }

            // 6b. Computer Lab free checker (compare another teacher's timetable photo)
            ComputerLabSettingsCard(
                appData = appData,
                isScanningPhoto = isScanningLabTeacherImage,
                onToggleEnabled = onToggleLabFreeEnabled,
                onSelectRule = onSelectLabFreeRule,
                onUploadTeacherPhoto = onUploadLabTeacherPhoto,
                onOpenPasteText = { showPasteLabTextDialog = true },
                onEditSavedGrid = onEditLabTeacherGrid,
                onViewWeeklyMatches = { showWeeklyLabMatchesDialog = true },
                onClearTeacherTimetable = onClearLabTeacherTimetable
            )

            // 7. Backup & Restore (Modular ZIP + Selective Restore + Legacy JSON)
            SettingsSectionCard(title = "Backup & Restore") {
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
            }

            // 7b. Scheduled Auto-Backup (Daily, Weekly, Monthly)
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
                onDeleteBackup = onDeleteAutoBackup
            )

            // 8. Reset to original timetable (two taps to confirm, keeps theme)
            SettingsSectionCard(title = "Reset") {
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
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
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
