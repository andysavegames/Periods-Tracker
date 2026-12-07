package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.OnboardingStep
import com.example.domain.OnboardingValidator
import com.example.domain.OnboardingWizardState
import com.example.domain.SpreadsheetImportResult
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.ui.components.PasteTimetableTextDialog
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.NavyHero

@Composable
fun OnboardingWizardScreen(
    appData: AppData,
    wizardState: OnboardingWizardState,
    snackbarHostState: SnackbarHostState,
    needsNotificationPermission: Boolean,
    needsExactAlarmPermission: Boolean,
    isScanningTimetableImage: Boolean,
    isScanningBellImage: Boolean,
    isScanningLabTeacherImage: Boolean,
    lastImportResult: SpreadsheetImportResult?,
    onNextStep: () -> Unit,
    onPrevStep: () -> Unit,
    onGoToStep: (OnboardingStep) -> Unit,
    onCloseRerun: () -> Unit,
    onFinishSetup: () -> Unit,
    onUpdateSettings: ((AppData) -> AppData) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onPickCustomBellChime: () -> Unit,
    onPreviewBellChime: () -> Unit,
    onPreviewSpokenAnnouncement: () -> Unit,
    onScanTimetablePhoto: () -> Unit,
    onPickSpreadsheetFile: () -> Unit,
    onParseTimetableText: (String) -> Unit,
    onScanBellNoticePhoto: () -> Unit,
    onParseBellNoticeText: (String) -> Unit,
    onConfirmCurrentBellSchedule: (String) -> Unit,
    onSaveBellSchedule: (String?, List<BellSlot>) -> Unit,
    onCreateBellScheduleCopy: (String, List<BellSlot>) -> Unit,
    onDeleteBellSchedule: (String) -> Unit,
    onSetActiveBellSchedule: (String?) -> Unit,
    onToggleSnackBreak: ((Boolean) -> Unit)? = null,
    onToggleLabFreeEnabled: (Boolean) -> Unit,
    onUploadLabTeacherPhoto: () -> Unit,
    onUploadLabTeacherExcel: () -> Unit = {},
    onParseLabTeacherText: (String) -> Unit,
    onEditLabTeacherGrid: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val step = wizardState.step
    val canAdvance = OnboardingValidator.canAdvanceFromStep(step, appData, wizardState)
    val blockingReason = OnboardingValidator.blockingReasonForStep(step, appData, wizardState)
    val scrollState = rememberScrollState()

    var showPasteTimetableDialog by remember { mutableStateOf(false) }
    var showPasteBellDialog by remember { mutableStateOf(false) }
    var showPasteLabDialog by remember { mutableStateOf(false) }

    LaunchedEffect(step) {
        scrollState.scrollTo(0)
    }

    // Back moves to the previous step, or closes rerun mode when on Step 1
    BackHandler(enabled = step.index > 0 || wizardState.isRerunMode) {
        if (step.index > 0) {
            onPrevStep()
        } else if (wizardState.isRerunMode) {
            onCloseRerun()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            OnboardingTopHeader(
                step = step,
                isRerunMode = wizardState.isRerunMode,
                onSelectStep = onGoToStep,
                onCloseRerun = onCloseRerun
            )
        },
        bottomBar = {
            OnboardingBottomBar(
                step = step,
                isRerunMode = wizardState.isRerunMode,
                canAdvance = canAdvance,
                blockingReason = blockingReason,
                onBack = {
                    if (step.index > 0) onPrevStep() else if (wizardState.isRerunMode) onCloseRerun()
                },
                onPrimaryClick = {
                    if (step == OnboardingStep.LAB_AND_FINISH) {
                        onFinishSetup()
                    } else {
                        onNextStep()
                    }
                }
            )
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("onboarding_wizard_screen")
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState.index >= initialState.index
                    if (forward) {
                        (slideInHorizontally(tween(260)) { it / 3 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(220)) { -it / 4 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(260)) { -it / 3 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(180)))
                    }
                },
                label = "onboarding_step_transition",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
            ) { activeStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    when (activeStep) {
                        OnboardingStep.WELCOME -> WelcomeStepContent(
                            isRerunMode = wizardState.isRerunMode
                        )

                        OnboardingStep.TEACHER_PROFILE -> TeacherProfileStepContent(
                            appData = appData,
                            onUpdateSettings = onUpdateSettings
                        )

                        OnboardingStep.ALARMS_AND_SOUND -> AlarmsAndSoundStepContent(
                            appData = appData,
                            needsNotificationPermission = needsNotificationPermission,
                            needsExactAlarmPermission = needsExactAlarmPermission,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                            onUpdateSettings = onUpdateSettings,
                            onPickCustomBellChime = onPickCustomBellChime,
                            onPreviewBellChime = onPreviewBellChime,
                            onPreviewSpokenAnnouncement = onPreviewSpokenAnnouncement
                        )

                        OnboardingStep.TIMETABLE -> TimetableStepContent(
                            appData = appData,
                            wizardState = wizardState,
                            isScanningTimetableImage = isScanningTimetableImage,
                            lastImportResult = lastImportResult,
                            onScanTimetablePhoto = onScanTimetablePhoto,
                            onPickSpreadsheetFile = onPickSpreadsheetFile,
                            onOpenPasteTimetableDialog = { showPasteTimetableDialog = true }
                        )

                        OnboardingStep.BELL_TIMINGS -> BellTimingsStepContent(
                            appData = appData,
                            wizardState = wizardState,
                            isScanningBellImage = isScanningBellImage,
                            onScanBellNoticePhoto = onScanBellNoticePhoto,
                            onOpenPasteBellDialog = { showPasteBellDialog = true },
                            onConfirmCurrentBellSchedule = onConfirmCurrentBellSchedule,
                            onSaveBellSchedule = onSaveBellSchedule,
                            onCreateBellScheduleCopy = onCreateBellScheduleCopy,
                            onDeleteBellSchedule = onDeleteBellSchedule,
                            onSetActiveBellSchedule = onSetActiveBellSchedule,
                            onParseBellNoticeText = onParseBellNoticeText,
                            onToggleSnackBreak = onToggleSnackBreak,
                            onShowMessage = onShowMessage
                        )

                        OnboardingStep.LAB_AND_FINISH -> LabAndFinishStepContent(
                            appData = appData,
                            wizardState = wizardState,
                            isScanningLabTeacherImage = isScanningLabTeacherImage,
                            onToggleLabFreeEnabled = onToggleLabFreeEnabled,
                            onUploadLabTeacherPhoto = onUploadLabTeacherPhoto,
                            onUploadLabTeacherExcel = onUploadLabTeacherExcel,
                            onOpenPasteLabTextDialog = { showPasteLabDialog = true },
                            onEditLabTeacherGrid = onEditLabTeacherGrid
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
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

    if (showPasteLabDialog) {
        PasteTimetableTextDialog(
            onDismiss = { showPasteLabDialog = false },
            onParse = { raw ->
                showPasteLabDialog = false
                onParseLabTeacherText(raw)
            }
        )
    }

    if (showPasteBellDialog) {
        OnboardingPasteBellNoticeDialog(
            onDismiss = { showPasteBellDialog = false },
            onParse = { raw ->
                showPasteBellDialog = false
                onParseBellNoticeText(raw)
            }
        )
    }
}

@Composable
private fun OnboardingTopHeader(
    step: OnboardingStep,
    isRerunMode: Boolean,
    onSelectStep: (OnboardingStep) -> Unit,
    onCloseRerun: () -> Unit
) {
    Surface(
        color = NavyHero,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isRerunMode) "Period Timer Setup Guide" else "Period Timer v2 Setup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Step ${step.index + 1} of ${OnboardingStep.totalSteps}  •  ${step.shortTitle}",
                        style = MaterialTheme.typography.labelMedium,
                        color = BusYellow,
                        modifier = Modifier.testTag("onboarding_step_label")
                    )
                }
                if (isRerunMode) {
                    IconButton(
                        onClick = onCloseRerun,
                        modifier = Modifier.testTag("onboarding_close_rerun")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close setup guide",
                            tint = Color.White
                        )
                    }
                }
            }

            // Segmented step progress bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OnboardingStep.entries.forEach { entry ->
                    val completedOrActive = entry.index <= step.index
                    val clickableBack = entry.index < step.index
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                when {
                                    entry == step -> BusYellow
                                    completedOrActive -> BusYellow.copy(alpha = 0.65f)
                                    else -> Color.White.copy(alpha = 0.2f)
                                }
                            )
                            .then(
                                if (clickableBack) {
                                    Modifier.clickable { onSelectStep(entry) }
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingBottomBar(
    step: OnboardingStep,
    isRerunMode: Boolean,
    canAdvance: Boolean,
    blockingReason: String?,
    onBack: () -> Unit,
    onPrimaryClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!canAdvance && !blockingReason.isNullOrBlank()) {
                Text(
                    text = blockingReason,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("onboarding_blocking_hint")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step.index > 0 || isRerunMode) {
                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .testTag("onboarding_back_button")
                    ) {
                        if (step.index > 0) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Back", fontWeight = FontWeight.SemiBold)
                        } else {
                            Text("Cancel", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                val isLastStep = step == OnboardingStep.LAB_AND_FINISH
                val primaryLabel = when {
                    step == OnboardingStep.WELCOME -> "Get Started"
                    isLastStep -> "Finish Setup"
                    else -> "Next"
                }

                Button(
                    onClick = onPrimaryClick,
                    enabled = canAdvance,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag(if (isLastStep) "onboarding_finish_button" else "onboarding_next_button")
                ) {
                    Text(primaryLabel, fontWeight = FontWeight.ExtraBold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = if (isLastStep) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingPasteBellNoticeDialog(
    onDismiss: () -> Unit,
    onParse: (String) -> Unit
) {
    var pastedText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Paste Bell Timings Text",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste your school's bell notice (e.g. Assembly 07:30-07:50, Period I 07:50-08:30, Recess 10:30-10:50).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pastedText,
                    onValueChange = { pastedText = it },
                    label = { Text("Bell timings text") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_paste_bell_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onParse(pastedText) },
                enabled = pastedText.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BusYellow,
                    contentColor = BusYellowDarkInk
                ),
                modifier = Modifier.testTag("onboarding_paste_bell_submit")
            ) {
                Text("Parse Timings", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
