package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.BellNoticeParseResult
import com.example.domain.BellNoticeParser
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import com.example.model.SlotType
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.NavyHero
import com.example.ui.theme.TabularClockStyle
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BellScheduleEditorCard(
    appData: AppData,
    isScanningImage: Boolean,
    onSaveSchedule: (scheduleName: String?, slots: List<BellSlot>) -> Unit,
    onCreateScheduleCopy: (newName: String, sourceSlots: List<BellSlot>) -> Unit,
    onDeleteSchedule: (name: String) -> Unit,
    onSetActiveSchedule: (scheduleName: String?) -> Unit,
    onScanNoticePhoto: () -> Unit,
    onPasteTimingText: (String) -> Unit,
    onValidationError: (String) -> Unit,
    embedded: Boolean = false,
    onToggleSnackBreak: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val activeGlobalName = ScheduleEngine.effectiveActiveProfileName(appData)
    var selectedScheduleName by remember(appData.prof.keys, activeGlobalName) {
        mutableStateOf(activeGlobalName)
    }
    if (selectedScheduleName != null && !appData.prof.containsKey(selectedScheduleName)) {
        selectedScheduleName = activeGlobalName
    }

    val activeSlots = remember(appData, selectedScheduleName) {
        if (selectedScheduleName == null) {
            appData.bells.sortedBy { it.s }
        } else {
            appData.prof[selectedScheduleName].orEmpty().sortedBy { it.s }
        }
    }

    var autoChain by remember { mutableStateOf(true) }
    var showCreateCopyDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var showShiftDialog by remember { mutableStateOf(false) }
    var durationEditIndex by remember { mutableStateOf<Int?>(null) }
    var newScheduleNameInput by remember { mutableStateOf("") }

    val baseStartLabel = remember(appData.bells, appData.h24) {
        ScheduleEngine.defaultScheduleDisplayName(appData)
    }
    val activeSpanLabel = remember(activeSlots, appData.h24) {
        ScheduleEngine.scheduleTimeSpanLabel(activeSlots, appData.h24)
    }
    val activeBadgeLabel = activeGlobalName ?: baseStartLabel

    Card(
        shape = RoundedCornerShape(if (embedded) 0.dp else 14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (embedded) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (embedded) 0.dp else 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(if (embedded) 0.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!embedded) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Bell time editor",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BusYellow
                    ) {
                        Text(
                            text = "Active: $activeBadgeLabel",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BusYellowDarkInk,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 1. Preset Switcher Chips (one-tap view & activate immediately for all days)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Saved schedules (tap any to activate immediately)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    PresetScheduleChip(
                        label = baseStartLabel,
                        selected = selectedScheduleName == null,
                        isActiveGlobal = activeGlobalName == null,
                        testTag = "bell_preset_default",
                        onClick = {
                            selectedScheduleName = null
                            if (activeGlobalName != null) {
                                onSetActiveSchedule(null)
                            }
                        }
                    )
                    appData.prof.keys.sorted().forEach { name ->
                        PresetScheduleChip(
                            label = name,
                            selected = selectedScheduleName == name,
                            isActiveGlobal = activeGlobalName == name,
                            testTag = "bell_preset_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
                            onClick = {
                                selectedScheduleName = name
                                if (activeGlobalName != name) {
                                    onSetActiveSchedule(name)
                                }
                            }
                        )
                    }
                }
            }

            // Live active status + copy / delete bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bell_active_status_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (activeSpanLabel.isNotEmpty()) {
                                "Active for all days • $activeSpanLabel"
                            } else {
                                "Active for all school days"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        newScheduleNameInput = ""
                        showCreateCopyDialog = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("bell_editor_create_copy_button")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy")
                }

                if (selectedScheduleName != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("bell_editor_delete_schedule_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete schedule",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 2. Fast Timing Update Toolbar: Scan photo (Offline OCR), Paste text, Shift start
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Quick update tools (100% offline)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onScanNoticePhoto,
                            enabled = !isScanningImage,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NavyHero,
                                contentColor = androidx.compose.ui.graphics.Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("bell_scan_photo_button")
                        ) {
                            if (isScanningImage) {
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
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isScanningImage) "Scanning" else "Scan photo",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = { showPasteDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("bell_paste_text_button")
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Paste", style = MaterialTheme.typography.labelMedium)
                        }

                        OutlinedButton(
                            onClick = { showShiftDialog = true },
                            enabled = activeSlots.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("bell_shift_start_button")
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Shift", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    // Auto-chain toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-chain following slots",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Tap a duration chip (e.g. 35m) or time to ripple later bells automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoChain,
                            onCheckedChange = { autoChain = it },
                            modifier = Modifier.testTag("bell_auto_chain_switch")
                        )
                    }

                    if (onToggleSnackBreak != null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include Snack / Food Break",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Off by default — Snack, Breakfast & Food breaks are skipped during bell scans (never treated as periods)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = appData.snackBreakEnabled,
                                onCheckedChange = onToggleSnackBreak,
                                modifier = Modifier.testTag("bell_snack_break_switch")
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            // 3. Slot rows with Start / End time pickers + Duration chip
            activeSlots.forEachIndexed { index, slot ->
                val durMin = (slot.e - slot.s).coerceAtLeast(1)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = ScheduleEngine.slotDisplayName(slot),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, hour, min ->
                                        val newStart = hour * 60 + min
                                        val targetEnd = if (autoChain) newStart + durMin else slot.e
                                        BellNoticeParser.updateSlotTimes(
                                            slots = activeSlots,
                                            index = index,
                                            newStart = newStart,
                                            newEnd = targetEnd,
                                            autoChain = autoChain
                                        ).onSuccess { updated ->
                                            onSaveSchedule(selectedScheduleName, updated)
                                        }.onFailure { err ->
                                            onValidationError(err.message ?: "Invalid start time.")
                                        }
                                    },
                                    slot.s / 60,
                                    slot.s % 60,
                                    appData.h24
                                ).show()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.testTag("bell_start_${index}")
                        ) {
                            Text(
                                text = ScheduleEngine.formatMinutesClock(slot.s, appData.h24),
                                style = TabularClockStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }

                        Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)

                        Surface(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, hour, min ->
                                        val newEnd = hour * 60 + min
                                        BellNoticeParser.updateSlotTimes(
                                            slots = activeSlots,
                                            index = index,
                                            newStart = slot.s,
                                            newEnd = newEnd,
                                            autoChain = autoChain
                                        ).onSuccess { updated ->
                                            onSaveSchedule(selectedScheduleName, updated)
                                        }.onFailure { err ->
                                            onValidationError(err.message ?: "End time must be after start time.")
                                        }
                                    },
                                    slot.e / 60,
                                    slot.e % 60,
                                    appData.h24
                                ).show()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.testTag("bell_end_${index}")
                        ) {
                            Text(
                                text = ScheduleEngine.formatMinutesClock(slot.e, appData.h24),
                                style = TabularClockStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }

                        Surface(
                            onClick = { durationEditIndex = index },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.testTag("bell_duration_${index}")
                        ) {
                            Text(
                                text = "${durMin}m",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Duration quick-picker dialog
    durationEditIndex?.let { idx ->
        val slot = activeSlots.getOrNull(idx)
        if (slot != null) {
            SlotDurationDialog(
                slotName = ScheduleEngine.slotDisplayName(slot),
                currentDuration = (slot.e - slot.s).coerceAtLeast(1),
                autoChain = autoChain,
                onDismiss = { durationEditIndex = null },
                onApplyDuration = { minutes ->
                    BellNoticeParser.updateSlotDuration(activeSlots, idx, minutes, autoChain)
                        .onSuccess { updated ->
                            onSaveSchedule(selectedScheduleName, updated)
                            durationEditIndex = null
                        }
                        .onFailure { err ->
                            onValidationError(err.message ?: "Invalid duration.")
                        }
                }
            )
        }
    }

    // Shift entire schedule dialog
    if (showShiftDialog && activeSlots.isNotEmpty()) {
        ShiftBellScheduleDialog(
            firstSlot = activeSlots.first(),
            use24h = appData.h24,
            onDismiss = { showShiftDialog = false },
            onShiftDelta = { deltaMin ->
                BellNoticeParser.shiftAllSlots(activeSlots, deltaMin)
                    .onSuccess { updated ->
                        onSaveSchedule(selectedScheduleName, updated)
                        showShiftDialog = false
                    }
                    .onFailure { err ->
                        onValidationError(err.message ?: "Could not shift schedule.")
                    }
            },
            onPickNewFirstStart = { newFirstStartMin ->
                BellNoticeParser.shiftToFirstStart(activeSlots, newFirstStartMin)
                    .onSuccess { updated ->
                        onSaveSchedule(selectedScheduleName, updated)
                        showShiftDialog = false
                    }
                    .onFailure { err ->
                        onValidationError(err.message ?: "Could not shift schedule.")
                    }
            }
        )
    }

    // Paste notice text dialog
    if (showPasteDialog) {
        PasteBellTimingsDialog(
            onDismiss = { showPasteDialog = false },
            onParse = { raw ->
                showPasteDialog = false
                onPasteTimingText(raw)
            }
        )
    }

    if (showCreateCopyDialog) {
        AlertDialog(
            onDismissRequest = { showCreateCopyDialog = false },
            title = { Text("Create bell schedule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Creates a copy of the current bell times and activates it immediately for all school days.")
                    OutlinedTextField(
                        value = newScheduleNameInput,
                        onValueChange = { newScheduleNameInput = it },
                        label = { Text("Schedule name (e.g., Exam day)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_schedule_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newScheduleNameInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateScheduleCopy(trimmed, activeSlots)
                            selectedScheduleName = trimmed
                            showCreateCopyDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateCopyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteConfirm && selectedScheduleName != null) {
        val targetName = selectedScheduleName!!
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete \"$targetName\"?") },
            text = { Text("Any dates or global default assigned to \"$targetName\" will revert to the Default bell schedule.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSchedule(targetName)
                        selectedScheduleName = null
                        showDeleteConfirm = false
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PresetScheduleChip(
    label: String,
    selected: Boolean,
    isActiveGlobal: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = if (isActiveGlobal) {
            {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Active schedule",
                    modifier = Modifier.size(16.dp)
                )
            }
        } else null,
        label = {
            Text(
                text = label,
                fontWeight = if (isActiveGlobal || selected) FontWeight.Bold else FontWeight.Medium
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = if (isActiveGlobal) BusYellow else MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = if (isActiveGlobal) BusYellowDarkInk else MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = if (isActiveGlobal) BusYellowDarkInk else MaterialTheme.colorScheme.onPrimaryContainer
        ),
        border = if (isActiveGlobal && !selected) {
            BorderStroke(1.5.dp, BusYellow)
        } else {
            FilterChipDefaults.filterChipBorder(enabled = true, selected = selected)
        },
        modifier = Modifier.testTag(testTag)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotDurationDialog(
    slotName: String,
    currentDuration: Int,
    autoChain: Boolean,
    onDismiss: () -> Unit,
    onApplyDuration: (Int) -> Unit
) {
    var customText by remember { mutableStateOf(currentDuration.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Duration • $slotName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (autoChain) {
                        "Pick a duration — all following slots will cascade automatically."
                    } else {
                        "Pick a duration for this slot only."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 20, 25, 30, 35, 40, 45, 50).forEach { mins ->
                        FilterChip(
                            selected = currentDuration == mins,
                            onClick = { onApplyDuration(mins) },
                            label = { Text("${mins}m") },
                            modifier = Modifier.testTag("duration_quick_$mins")
                        )
                    }
                }
                OutlinedTextField(
                    value = customText,
                    onValueChange = { input -> customText = input.filter { it.isDigit() } },
                    label = { Text("Custom minutes (5–240)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = customText.toIntOrNull()
                    if (parsed != null) onApplyDuration(parsed)
                }
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShiftBellScheduleDialog(
    firstSlot: BellSlot,
    use24h: Boolean,
    onDismiss: () -> Unit,
    onShiftDelta: (Int) -> Unit,
    onPickNewFirstStart: (Int) -> Unit
) {
    val context = LocalContext.current
    val firstName = ScheduleEngine.slotDisplayName(firstSlot)
    val firstClock = ScheduleEngine.formatMinutesClock(firstSlot.s, use24h)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Shift entire schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Move every slot together while keeping each period's length unchanged.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, hour, min ->
                                onPickNewFirstStart(hour * 60 + min)
                            },
                            firstSlot.s / 60,
                            firstSlot.s % 60,
                            use24h
                        ).show()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shift_pick_first_start_button")
                ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Set $firstName start (now $firstClock)", fontWeight = FontWeight.Bold)
                }

                Text(
                    text = "Or shift by offset",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(-60 to "-1 hr", -30 to "-30 min", 30 to "+30 min", 60 to "+1 hr", 120 to "+2 hr").forEach { (delta, label) ->
                        OutlinedButton(
                            onClick = { onShiftDelta(delta) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("shift_delta_$delta")
                        ) {
                            Text(label)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PasteBellTimingsDialog(
    onDismiss: () -> Unit,
    onParse: (String) -> Unit
) {
    var pastedText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste bell timings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste timings from a WhatsApp message or circular (e.g., \"I 10:00 AM TO 10:40 AM\").",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = pastedText,
                    onValueChange = { pastedText = it },
                    label = { Text("Bell timings text") },
                    placeholder = {
                        Text("MORNING ASSEMBLY: 09:40 AM TO 10:00 AM\nI 10:00 AM TO 10:40 AM\n...")
                    },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_bell_timings_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onParse(pastedText) },
                enabled = pastedText.isNotBlank(),
                modifier = Modifier.testTag("paste_bell_timings_parse_button")
            ) {
                Text("Parse timings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ParsedBellReviewDialog(
    result: BellNoticeParseResult,
    use24h: Boolean,
    onDismiss: () -> Unit,
    onSaveAndActivate: (presetName: String, slots: List<BellSlot>) -> Unit,
    onSavePresetOnly: (presetName: String, slots: List<BellSlot>) -> Unit,
    hasActivePhoto: Boolean = false,
    isRescanning: Boolean = false,
    inlineErrorMessage: String? = null,
    onDismissInlineError: (() -> Unit)? = null,
    onRotateAndRescan: (() -> Unit)? = null,
    onOpenCropRotate: (() -> Unit)? = null,
    onScanWithAiVision: (() -> Unit)? = null,
    onToggleSnackBreak: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    var presetName by remember(result) { mutableStateOf(result.suggestedPresetName) }
    var editableSlots by remember(result) { mutableStateOf(result.slots.sortedBy { it.s }) }
    var showRawOcr by remember(result) { mutableStateOf(false) }

    val missingPeriodIndices = remember(editableSlots) {
        (0..7).filter { pIdx -> editableSlots.none { it.k == pIdx } }
    }

    fun addMissingPeriod(periodIdx: Int) {
        val periodDurations = editableSlots
            .filter { it.t == SlotType.PERIOD }
            .map { (it.e - it.s).coerceIn(20, 60) }
            .sorted()
        val typicalDur = if (periodDurations.isNotEmpty()) periodDurations[periodDurations.size / 2] else 40
        val nextPeriod = editableSlots.firstOrNull { (it.k ?: -1) > periodIdx }
        val prevPeriod = editableSlots.lastOrNull { (it.k ?: -1) in 0 until periodIdx }
        val (startMin, endMin) = when {
            nextPeriod != null && prevPeriod == null -> {
                val e = nextPeriod.s
                val s = (e - typicalDur).coerceAtLeast(6 * 60)
                s to e
            }
            prevPeriod != null -> {
                val s = prevPeriod.e
                val e = (s + typicalDur).coerceAtMost(23 * 60 + 55)
                s to e
            }
            else -> (8 * 60) to (8 * 60 + typicalDur)
        }
        val newSlot = BellSlot(
            n = DefaultSeedData.ROMAN_PERIODS[periodIdx],
            t = SlotType.PERIOD,
            k = periodIdx,
            s = startMin,
            e = endMin
        )
        editableSlots = (editableSlots + newSlot).sortedBy { it.s }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Review detected timings (${editableSlots.size} slots)")
                Text(
                    text = buildString {
                        append(result.scanEngineLabel)
                        if (result.appliedRotationDegrees != 0) append(" (${result.appliedRotationDegrees}°)")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (isRescanning) {
                    LinearProgressIndicator(
                        color = BusYellow,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (hasActivePhoto) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Need better accuracy? Rotate, crop, or use AI Vision:",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (onRotateAndRescan != null) {
                                    OutlinedButton(
                                        onClick = onRotateAndRescan,
                                        enabled = !isRescanning,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("bell_review_rotate_rescan_button")
                                    ) {
                                        Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Rotate", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                                if (onOpenCropRotate != null) {
                                    OutlinedButton(
                                        onClick = onOpenCropRotate,
                                        enabled = !isRescanning,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(0.85f)
                                            .heightIn(min = 48.dp)
                                            .testTag("bell_review_crop_button")
                                    ) {
                                        Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Crop", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                                if (onScanWithAiVision != null) {
                                    Button(
                                        onClick = onScanWithAiVision,
                                        enabled = !isRescanning,
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = BusYellow,
                                            contentColor = BusYellowDarkInk
                                        ),
                                        modifier = Modifier
                                            .weight(1.1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("bell_review_ai_vision_button")
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("AI Vision", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!inlineErrorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bell_review_inline_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = inlineErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            if (onDismissInlineError != null) {
                                IconButton(
                                    onClick = onDismissInlineError,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss error",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (onToggleSnackBreak != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include Snack / Food Break",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (result.hasSnackBreakDetected) {
                                        "Snack/Food break found in notice — toggle ON to keep it"
                                    } else {
                                        "Off by default — Snack/Food breaks are never treated as periods"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = result.includeSnackBreak,
                                onCheckedChange = onToggleSnackBreak,
                                modifier = Modifier.testTag("bell_review_snack_break_switch")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Preset name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("parsed_preset_name_input")
                )

                // Quick shortcut if any period (like Period I) was missing from a blurry notice
                if (missingPeriodIndices.isNotEmpty()) {
                    val firstMissing = missingPeriodIndices.first()
                    val roman = DefaultSeedData.ROMAN_PERIODS[firstMissing]
                    OutlinedButton(
                        onClick = { addMissingPeriod(firstMissing) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("parsed_add_missing_period_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add missing Period $roman")
                    }
                }

                Text(
                    text = "Tap any slot time to adjust its start time (duration preserved).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        editableSlots.forEachIndexed { idx, slot ->
                            val dur = (slot.e - slot.s).coerceAtLeast(1)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        TimePickerDialog(
                                            context,
                                            { _, hour, min ->
                                                val newStart = hour * 60 + min
                                                val newEnd = (newStart + dur).coerceAtMost(23 * 60 + 59)
                                                if (newEnd > newStart) {
                                                    val updated = editableSlots.toMutableList()
                                                    updated[idx] = slot.copy(s = newStart, e = newEnd)
                                                    editableSlots = updated.sortedBy { it.s }
                                                }
                                            },
                                            slot.s / 60,
                                            slot.s % 60,
                                            use24h
                                        ).show()
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ScheduleEngine.slotDisplayName(slot),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${ScheduleEngine.formatMinutesClock(slot.s, use24h)} – ${ScheduleEngine.formatMinutesClock(slot.e, use24h)} (${dur}m)",
                                    style = TabularClockStyle,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (editableSlots.size > 1) {
                                    IconButton(
                                        onClick = {
                                            editableSlots = editableSlots.filterIndexed { i, _ -> i != idx }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove ${ScheduleEngine.slotDisplayName(slot)}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (result.warnings.isNotEmpty()) {
                    Text(
                        text = result.warnings.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (result.rawOcrLines.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showRawOcr = !showRawOcr }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("parsed_bell_raw_ocr_toggle"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "View detected OCR text (${result.rawOcrLines.size} lines)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = if (showRawOcr) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (showRawOcr) "Hide detected OCR text" else "Show detected OCR text"
                                )
                            }
                            if (showRawOcr) {
                                HorizontalDivider()
                                Text(
                                    text = result.rawOcrLines.joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                        .testTag("parsed_bell_raw_ocr_text")
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        val name = presetName.trim().ifEmpty { result.suggestedPresetName }
                        onSaveAndActivate(name, editableSlots)
                    },
                    enabled = editableSlots.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("parsed_save_and_activate_button")
                ) {
                    Text("Save & use for all days", fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    OutlinedButton(
                        onClick = {
                            val name = presetName.trim().ifEmpty { result.suggestedPresetName }
                            onSavePresetOnly(name, editableSlots)
                        },
                        enabled = editableSlots.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("parsed_save_preset_only_button")
                    ) {
                        Text("Save preset")
                    }
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun AddHolidayRangeDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, from: LocalDate, to: LocalDate) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var fromDate by remember { mutableStateOf(LocalDate.now()) }
    var toDate by remember { mutableStateOf(LocalDate.now()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add holiday range") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Holiday name") },
                    placeholder = { Text("e.g., Diwali break") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("holiday_name_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    fromDate = LocalDate.of(y, m + 1, d)
                                    if (toDate.isBefore(fromDate)) toDate = fromDate
                                    errorMsg = null
                                },
                                fromDate.year,
                                fromDate.monthValue - 1,
                                fromDate.dayOfMonth
                            ).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(fromDate.toString())
                    }

                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    toDate = LocalDate.of(y, m + 1, d)
                                    errorMsg = null
                                },
                                toDate.year,
                                toDate.monthValue - 1,
                                toDate.dayOfMonth
                            ).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(toDate.toString())
                    }
                }

                errorMsg?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (toDate.isBefore(fromDate)) {
                        errorMsg = "End date must be on or after start date."
                    } else {
                        onAdd(name.trim().ifEmpty { "Holiday" }, fromDate, toDate)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("confirm_add_holiday_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun RestoreBackupDialog(
    onDismiss: () -> Unit,
    onRestorePastedJson: (String) -> Unit,
    onPickJsonFile: () -> Unit
) {
    var jsonText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste backup JSON below or pick a saved .json file.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    label = { Text("Backup JSON") },
                    minLines = 4,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_json_input")
                )
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickJsonFile()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("restore_pick_file_button")
                ) {
                    Text("Pick .json file from storage")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (jsonText.isNotBlank()) {
                        onRestorePastedJson(jsonText)
                        onDismiss()
                    }
                },
                enabled = jsonText.isNotBlank(),
                modifier = Modifier.testTag("restore_confirm_button")
            ) {
                Text("Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
