package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.alerts.BellChimeStyle
import com.example.domain.ComputerLabComparator
import com.example.domain.LabFreeRule
import com.example.domain.OnboardingValidator
import com.example.domain.OnboardingWizardState
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImportResult
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.ui.components.BellScheduleEditorCard
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHero
import com.example.ui.theme.TealRelaxed

@Composable
internal fun WelcomeStepContent(isRerunMode: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Hero banner image with Navy gradient overlay
        Card(
            shape = RoundedCornerShape(18.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_onboarding_welcome_1796544272461),
                    contentDescription = "Period Timer v2 school bell and timetable illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    NavyHero.copy(alpha = 0.55f),
                                    NavyHero.copy(alpha = 0.92f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BusYellow
                    ) {
                        Text(
                            text = if (isRerunMode) "SETUP GUIDE • v2" else "WELCOME TO PERIOD TIMER v2",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = BusYellowDarkInk,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Your smart classroom bell & weekly timetable assistant",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        Text(
            text = "Let's personalize Period Timer in a few quick steps so your live countdown, bell chimes, and weekly classes are ready from day one.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val highlights = listOf(
            Triple(
                Icons.Default.NotificationsActive,
                "Exact Period Alarms & Voice Bells",
                "Get on-time alerts, warning chimes before a period ends, and optional spoken announcements."
            ),
            Triple(
                Icons.Default.DocumentScanner,
                "Scan Timetable & Bell Photos Offline",
                "Snap or pick a printed timetable photo, import Excel/CSV, or scan school bell notices on-device."
            ),
            Triple(
                Icons.Default.CalendarViewWeek,
                "Live Now, Day & Week Views",
                "See what class you're teaching right now, upcoming periods, and quick one-day swaps."
            ),
            Triple(
                Icons.AutoMirrored.Filled.MenuBook,
                "Class Notes & Syllabus Sync",
                "Log topics taught per class and keep multi-section chapters in sync effortlessly."
            ),
            Triple(
                Icons.Default.Computer,
                "Optional Computer Lab Free Checker",
                "Compare with another teacher's timetable to see instantly when the computer lab is free."
            )
        )

        highlights.forEach { (icon, title, body) ->
            FeatureHighlightRow(icon = icon, title = title, body = body)
        }
    }
}

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    title: String,
    body: String
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NavyHero.copy(alpha = 0.10f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TeacherProfileStepContent(
    appData: AppData,
    onUpdateSettings: ((AppData) -> AppData) -> Unit
) {
    var teacherDraft by remember(appData.teacher) { mutableStateOf(appData.teacher) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepHeaderCard(
            icon = Icons.Default.Person,
            title = "Teacher Profile & Look",
            subtitle = "Optionally add your name for the app header, widgets, and exported class notes, or leave it blank.",
            badgeText = "Optional"
        )

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = teacherDraft,
                    onValueChange = { next ->
                        teacherDraft = next
                        onUpdateSettings { it.copy(teacher = next) }
                    },
                    label = { Text("Teacher Name (Optional)") },
                    placeholder = { Text("e.g. Mr. Sharma or Ms. Anita") },
                    singleLine = true,
                    isError = false,
                    supportingText = {
                        Text("Optional — shown in the top bar and widgets. Leave blank to continue without a name.")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_teacher_name_input")
                )

                HorizontalDivider()

                Text(
                    text = "App Theme",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Match phone", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
                        FilterChip(
                            selected = appData.theme == key,
                            onClick = { onUpdateSettings { it.copy(theme = key) } },
                            label = { Text(label) },
                            modifier = Modifier.testTag("onboarding_theme_$key")
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "24-hour clock format",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (appData.h24) "Shows times like 13:45" else "Shows times like 1:45 PM",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = appData.h24,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(h24 = checked) } },
                        modifier = Modifier.testTag("onboarding_h24_switch")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlarmsAndSoundStepContent(
    appData: AppData,
    needsNotificationPermission: Boolean,
    needsExactAlarmPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onUpdateSettings: ((AppData) -> AppData) -> Unit,
    onPickCustomBellChime: () -> Unit,
    onPreviewBellChime: () -> Unit,
    onPreviewSpokenAnnouncement: () -> Unit
) {
    val activeStyle = BellChimeStyle.fromId(appData.chimeStyle)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepHeaderCard(
            icon = Icons.Default.NotificationsActive,
            title = "Alarms, Bell Chime & Voice",
            subtitle = "Choose how Period Timer alerts you when a class starts or is about to finish.",
            badgeText = "Recommended"
        )

        if (needsNotificationPermission || needsExactAlarmPermission) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = NavyHero),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Permissions for Reliable Bell Alerts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BusYellow
                    )
                    if (needsNotificationPermission) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Allow notifications so bell alerts appear on screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onRequestNotificationPermission,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BusYellow,
                                    contentColor = BusYellowDarkInk
                                ),
                                modifier = Modifier.testTag("onboarding_allow_notif_button")
                            ) {
                                Text("Allow", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (needsExactAlarmPermission) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Allow exact alarms so bells ring on the exact minute.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onOpenExactAlarmSettings,
                                border = BorderStroke(1.dp, BusYellow),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = BusYellow),
                                modifier = Modifier.testTag("onboarding_exact_alarm_button")
                            ) {
                                Text("Enable")
                            }
                        }
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OnboardingToggleRow(
                    title = "Period Start & Warning Alerts",
                    subtitle = "Ring when each period begins and warn before it ends.",
                    checked = appData.notif,
                    testTag = "onboarding_notif_switch",
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(notif = checked) } }
                )

                Text(
                    text = "Warning before period ends",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 2 to "2 min", 5 to "5 min", 10 to "10 min").forEach { (mins, label) ->
                        FilterChip(
                            selected = appData.lead == mins,
                            onClick = { onUpdateSettings { it.copy(lead = mins) } },
                            label = { Text(label) },
                            modifier = Modifier.testTag("onboarding_warn_$mins")
                        )
                    }
                }

                HorizontalDivider()

                OnboardingToggleRow(
                    title = "Play Bell Chime Sound",
                    subtitle = activeStyle.description,
                    checked = appData.snd,
                    testTag = "onboarding_sound_switch",
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(snd = checked) } }
                )

                if (appData.snd) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BellChimeStyle.entries.forEach { style ->
                            FilterChip(
                                selected = activeStyle == style,
                                onClick = {
                                    onUpdateSettings { it.copy(chimeStyle = style.id) }
                                    if (style == BellChimeStyle.CUSTOM && appData.customChimeUri.isBlank()) {
                                        onPickCustomBellChime()
                                    }
                                },
                                label = { Text(style.label) },
                                modifier = Modifier.testTag("onboarding_chime_${style.id}")
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (activeStyle == BellChimeStyle.CUSTOM) {
                            OutlinedButton(
                                onClick = onPickCustomBellChime,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("onboarding_pick_custom_chime")
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(appData.customChimeTitle.ifBlank { "Pick tone" }, maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = onPreviewBellChime,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("onboarding_test_chime")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Chime")
                        }
                    }
                }

                HorizontalDivider()

                OnboardingToggleRow(
                    title = "Spoken Voice Announcements",
                    subtitle = "Speaks the period & class name aloud at bell time.",
                    checked = appData.voiceAnnounce,
                    testTag = "onboarding_voice_switch",
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(voiceAnnounce = checked) } }
                )

                if (appData.voiceAnnounce) {
                    OutlinedButton(
                        onClick = onPreviewSpokenAnnouncement,
                        modifier = Modifier.testTag("onboarding_test_voice")
                    ) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Voice Announcement")
                    }
                }
            }
        }
    }
}

@Composable
internal fun TimetableStepContent(
    appData: AppData,
    wizardState: OnboardingWizardState,
    isScanningTimetableImage: Boolean,
    lastImportResult: SpreadsheetImportResult?,
    onScanTimetablePhoto: () -> Unit,
    onPickSpreadsheetFile: () -> Unit,
    onOpenPasteTimetableDialog: () -> Unit
) {
    val classCount = remember(appData.tt) { OnboardingValidator.scheduledClassCount(appData) }
    val isReady = wizardState.timetableConfirmed && classCount > 0

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepHeaderCard(
            icon = Icons.Default.CalendarViewWeek,
            title = "Your Weekly Timetable",
            subtitle = "Scan a photo of your printed timetable, import an Excel/CSV sheet, or paste your weekly periods.",
            badgeText = "Required"
        )

        // Status banner
        StatusBannerCard(
            ready = isReady,
            readyTitle = "Weekly timetable ready ($classCount classes)",
            readySubtitle = wizardState.timetableSourceLabel.ifBlank { "Loaded into Mon–Sat schedule." },
            pendingTitle = "Timetable setup required",
            pendingSubtitle = "Choose one of the options below to load your Mon–Sat classes before continuing."
        )

        if (isReady) {
            // Compact Mon–Sat preview chips
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Weekly class distribution",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val days = listOf("1" to "Mon", "2" to "Tue", "3" to "Wed", "4" to "Thu", "5" to "Fri", "6" to "Sat")
                        days.forEach { (key, shortDay) ->
                            val dayCount = appData.tt[key].orEmpty().count { it.isNotBlank() }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(shortDay, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "$dayCount",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Action 1: Photo Scan (Offline OCR)
        Button(
            onClick = onScanTimetablePhoto,
            enabled = !isScanningTimetableImage,
            colors = ButtonDefaults.buttonColors(
                containerColor = NavyHero,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("onboarding_scan_timetable_photo")
        ) {
            if (isScanningTimetableImage) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = BusYellow,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Scanning timetable photo…", fontWeight = FontWeight.SemiBold)
            } else {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = BusYellow)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Scan Timetable Photo (Offline OCR)", fontWeight = FontWeight.Bold)
            }
        }

        // Action 2: Excel / CSV import
        OutlinedButton(
            onClick = onPickSpreadsheetFile,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("onboarding_import_spreadsheet")
        ) {
            Icon(Icons.Default.FileUpload, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text("Import Excel / CSV File (.xlsx, .csv)", fontWeight = FontWeight.SemiBold)
        }

        // Action 3: Paste text
        OutlinedButton(
            onClick = onOpenPasteTimetableDialog,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("onboarding_paste_timetable_text")
        ) {
            Icon(Icons.Default.ContentPaste, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text("Paste Weekly Timetable Text", fontWeight = FontWeight.SemiBold)
        }

        if (lastImportResult != null && !lastImportResult.success) {
            Text(
                text = lastImportResult.summaryMessage(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
internal fun BellTimingsStepContent(
    appData: AppData,
    wizardState: OnboardingWizardState,
    isScanningBellImage: Boolean,
    onScanBellNoticePhoto: () -> Unit,
    onOpenPasteBellDialog: () -> Unit,
    onConfirmCurrentBellSchedule: (String) -> Unit,
    onSaveBellSchedule: (String?, List<BellSlot>) -> Unit,
    onCreateBellScheduleCopy: (String, List<BellSlot>) -> Unit,
    onDeleteBellSchedule: (String) -> Unit,
    onSetActiveBellSchedule: (String?) -> Unit,
    onParseBellNoticeText: (String) -> Unit,
    onToggleSnackBreak: ((Boolean) -> Unit)? = null,
    onShowMessage: (String) -> Unit
) {
    var showInlineEditor by remember { mutableStateOf(false) }
    val activeProfileName = ScheduleEngine.effectiveActiveProfileName(appData)
    val activeLabel = activeProfileName ?: ScheduleEngine.defaultScheduleDisplayName(appData)
    val activeSlots = remember(appData, activeProfileName) {
        if (activeProfileName == null) appData.bells.sortedBy { it.s }
        else appData.prof[activeProfileName].orEmpty().sortedBy { it.s }.ifEmpty { appData.bells.sortedBy { it.s } }
    }
    val spanLabel = remember(activeSlots, appData.h24) {
        ScheduleEngine.scheduleTimeSpanLabel(activeSlots, appData.h24)
    }
    val isReady = wizardState.bellsConfirmed && appData.bells.isNotEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepHeaderCard(
            icon = Icons.Default.Schedule,
            title = "School Bell Timings",
            subtitle = "Scan your school's bell timing notice photo, paste timings text, or confirm & customize the schedule below.",
            badgeText = "Required"
        )

        StatusBannerCard(
            ready = isReady,
            readyTitle = "Bell timings confirmed",
            readySubtitle = wizardState.bellsSourceLabel.ifBlank { "$activeLabel • $spanLabel" },
            pendingTitle = "Bell timings setup required",
            pendingSubtitle = "Scan your bell notice photo, paste timings, or confirm the school timings below."
        )

        // Action 1: Scan bell timing photo
        Button(
            onClick = onScanBellNoticePhoto,
            enabled = !isScanningBellImage,
            colors = ButtonDefaults.buttonColors(
                containerColor = NavyHero,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("onboarding_scan_bell_photo")
        ) {
            if (isScanningBellImage) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = BusYellow,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Scanning bell timings photo…", fontWeight = FontWeight.SemiBold)
            } else {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = BusYellow)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Scan Bell Timing Photo (Offline OCR)", fontWeight = FontWeight.Bold)
            }
        }

        // Action 2: Paste timings text
        OutlinedButton(
            onClick = onOpenPasteBellDialog,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("onboarding_paste_bell_text")
        ) {
            Icon(Icons.Default.ContentPaste, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text("Paste Bell Timings Text", fontWeight = FontWeight.SemiBold)
        }

        // Current Bell Schedule preview & quick confirm
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Current Schedule: $activeLabel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$spanLabel • ${activeSlots.size} bell slots",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { showInlineEditor = !showInlineEditor },
                        modifier = Modifier.testTag("onboarding_toggle_bell_editor")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (showInlineEditor) "Hide Editor" else "Edit")
                    }
                }

                if (!showInlineEditor) {
                    activeSlots.take(4).forEach { slot ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(slot.n, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text(
                                "${ScheduleEngine.formatMinutesClock(slot.s, appData.h24)} – ${ScheduleEngine.formatMinutesClock(slot.e, appData.h24)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (activeSlots.size > 4) {
                        Text(
                            text = "+ ${activeSlots.size - 4} more slots",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (!isReady) {
                        Button(
                            onClick = {
                                onConfirmCurrentBellSchedule("$activeLabel ($spanLabel)")
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BusYellow,
                                contentColor = BusYellowDarkInk
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("onboarding_confirm_current_bells")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Confirm These Bell Timings", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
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
            }
        }
    }
}

@Composable
internal fun LabAndFinishStepContent(
    appData: AppData,
    wizardState: OnboardingWizardState,
    isScanningLabTeacherImage: Boolean,
    onToggleLabFreeEnabled: (Boolean) -> Unit,
    onUploadLabTeacherPhoto: () -> Unit,
    onUploadLabTeacherExcel: () -> Unit = {},
    onOpenPasteLabTextDialog: () -> Unit,
    onEditLabTeacherGrid: () -> Unit
) {
    val hasLabTimetable = remember(appData.labTeacherTt) {
        ComputerLabComparator.hasUploadedTimetable(appData.labTeacherTt)
    }
    val labRule = remember(appData.labFreeRule) { LabFreeRule.fromId(appData.labFreeRule) }
    val labSummary = remember(appData.tt, appData.labTeacherTt, labRule, hasLabTimetable) {
        if (hasLabTimetable) {
            ComputerLabComparator.computeWeeklyComparison(appData.tt, appData.labTeacherTt, labRule)
        } else {
            null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepHeaderCard(
            icon = Icons.Default.Computer,
            title = "Computer Lab Free & Finish",
            subtitle = "Turn this on if you share the Computer Lab with another teacher. Leave it off if not needed.",
            badgeText = "Optional"
        )

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OnboardingToggleRow(
                    title = "Enable Computer Lab Free Checker",
                    subtitle = "Automatically shows whether the lab is free during your classes.",
                    checked = appData.labFreeEnabled,
                    testTag = "onboarding_lab_toggle",
                    onCheckedChange = onToggleLabFreeEnabled
                )

                if (appData.labFreeEnabled) {
                    HorizontalDivider()

                    StatusBannerCard(
                        ready = hasLabTimetable,
                        readyTitle = "Other teacher's timetable uploaded",
                        readySubtitle = buildString {
                            append(appData.labTeacherName.ifBlank { "Other teacher" })
                            if (labSummary != null) {
                                append(" • ${labSummary.freeLabPeriods} of ${labSummary.totalClass3To5Periods} Class 3–5 periods free")
                            }
                        },
                        pendingTitle = "Other teacher's timetable required",
                        pendingSubtitle = "Since Computer Lab Free is turned on, upload the other teacher's timetable (or turn off the toggle) before finishing."
                    )

                    Button(
                        onClick = onUploadLabTeacherPhoto,
                        enabled = !isScanningLabTeacherImage,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NavyHero,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("onboarding_lab_upload_photo")
                    ) {
                        if (isScanningLabTeacherImage) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = BusYellow,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scanning teacher timetable…")
                        } else {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = BusYellow)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (hasLabTimetable) "Replace Teacher Timetable Photo" else "Upload Other Teacher Photo",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onUploadLabTeacherExcel,
                        enabled = !isScanningLabTeacherImage,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_lab_upload_excel")
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Import Excel / CSV (.xlsx, .csv)", fontWeight = FontWeight.SemiBold)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onOpenPasteLabTextDialog,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("onboarding_lab_paste_text")
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paste Text")
                        }
                        if (hasLabTimetable) {
                            OutlinedButton(
                                onClick = onEditLabTeacherGrid,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("onboarding_lab_edit_grid")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Grid")
                            }
                        }
                    }
                }
            }
        }

        // Final Setup Readiness Summary
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Setup Checklist",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                ChecklistSummaryRow(
                    label = "Teacher Name",
                    value = appData.teacher.trim().ifBlank { "Skipped (optional)" },
                    ok = true
                )
                ChecklistSummaryRow(
                    label = "Alarms & Sound",
                    value = if (appData.notif) {
                        "${BellChimeStyle.fromId(appData.chimeStyle).label}${if (appData.voiceAnnounce) " + Voice" else ""}"
                    } else {
                        "Alerts muted"
                    },
                    ok = true
                )
                val classCount = OnboardingValidator.scheduledClassCount(appData)
                ChecklistSummaryRow(
                    label = "Weekly Timetable",
                    value = if (wizardState.timetableConfirmed && classCount > 0) "$classCount classes loaded" else "Not configured",
                    ok = wizardState.timetableConfirmed && classCount > 0
                )
                ChecklistSummaryRow(
                    label = "Bell Timings",
                    value = if (wizardState.bellsConfirmed && appData.bells.isNotEmpty()) {
                        wizardState.bellsSourceLabel.ifBlank { "${appData.bells.size} slots" }
                    } else {
                        "Not confirmed"
                    },
                    ok = wizardState.bellsConfirmed && appData.bells.isNotEmpty()
                )
                ChecklistSummaryRow(
                    label = "Computer Lab Free",
                    value = when {
                        !appData.labFreeEnabled -> "Off (optional)"
                        hasLabTimetable -> "Ready (${appData.labTeacherName.ifBlank { "Other teacher" }})"
                        else -> "Upload required"
                    },
                    ok = OnboardingValidator.isLabRequirementSatisfied(appData)
                )
            }
        }
    }
}

@Composable
private fun StepHeaderCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = BusYellow.copy(alpha = 0.22f),
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (badgeText.equals("Required", ignoreCase = true)) {
                        BusYellow
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (badgeText.equals("Required", ignoreCase = true)) {
                            BusYellowDarkInk
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusBannerCard(
    ready: Boolean,
    readyTitle: String,
    readySubtitle: String,
    pendingTitle: String,
    pendingSubtitle: String
) {
    val bgColor = if (ready) TealRelaxed else MaterialTheme.colorScheme.surfaceVariant
    val titleColor = if (ready) Color.White else MaterialTheme.colorScheme.onSurface
    val subColor = if (ready) MintCountdown else MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = if (ready) MintCountdown else BusYellow

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (ready) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                contentDescription = if (ready) "Ready" else "Action needed",
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (ready) readyTitle else pendingTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = titleColor
                )
                Text(
                    text = if (ready) readySubtitle else pendingSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subColor
                )
            }
        }
    }
}

@Composable
private fun OnboardingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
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

@Composable
private fun ChecklistSummaryRow(
    label: String,
    value: String,
    ok: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                contentDescription = if (ok) "Ready" else "Missing",
                tint = if (ok) TealRelaxed else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            fontWeight = if (ok) FontWeight.Normal else FontWeight.SemiBold
        )
    }
}
