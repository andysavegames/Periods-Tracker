package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.ui.theme.TabularClockStyle
import java.time.LocalDate

@Composable
fun BellScheduleEditorCard(
    appData: AppData,
    onSaveSchedule: (scheduleName: String?, slots: List<BellSlot>) -> Unit,
    onCreateScheduleCopy: (newName: String, sourceSlots: List<BellSlot>) -> Unit,
    onDeleteSchedule: (name: String) -> Unit,
    onValidationError: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedScheduleName by remember(appData.prof.keys) { mutableStateOf<String?>(null) }
    if (selectedScheduleName != null && !appData.prof.containsKey(selectedScheduleName)) {
        selectedScheduleName = null
    }

    val activeSlots = remember(appData, selectedScheduleName) {
        if (selectedScheduleName == null) {
            appData.bells.sortedBy { it.s }
        } else {
            appData.prof[selectedScheduleName].orEmpty().sortedBy { it.s }
        }
    }

    var dropdownExpanded by remember { mutableStateOf(false) }
    var showCreateCopyDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var newScheduleNameInput by remember { mutableStateOf("") }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Bell time editor",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Schedule picker & Create / Delete controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { dropdownExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bell_editor_schedule_selector")
                    ) {
                        Text(selectedScheduleName ?: "Default")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select bell schedule")
                    }
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Default") },
                            onClick = {
                                selectedScheduleName = null
                                dropdownExpanded = false
                            }
                        )
                        appData.prof.keys.sorted().forEach { name ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = {
                                    selectedScheduleName = name
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        newScheduleNameInput = ""
                        showCreateCopyDialog = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("bell_editor_create_copy_button")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy")
                }

                if (selectedScheduleName != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("bell_editor_delete_schedule_button")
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

            HorizontalDivider()

            // Slot rows with Start / End time pickers
            activeSlots.forEachIndexed { index, slot ->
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, hour, min ->
                                        val newStart = hour * 60 + min
                                        if (newStart >= slot.e) {
                                            onValidationError("Start time must be earlier than end time.")
                                        } else {
                                            val updated = activeSlots.toMutableList()
                                            updated[index] = slot.copy(s = newStart)
                                            onSaveSchedule(selectedScheduleName, updated)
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
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }

                        Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)

                        Surface(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, hour, min ->
                                        val newEnd = hour * 60 + min
                                        if (newEnd <= slot.s) {
                                            onValidationError("End time must be after start time.")
                                        } else {
                                            val updated = activeSlots.toMutableList()
                                            updated[index] = slot.copy(e = newEnd)
                                            onSaveSchedule(selectedScheduleName, updated)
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
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateCopyDialog) {
        AlertDialog(
            onDismissRequest = { showCreateCopyDialog = false },
            title = { Text("Create bell schedule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Creates a copy of the currently selected bell times that you can assign to any date on the Day tab.")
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
            text = { Text("Any dates assigned to \"$targetName\" will revert to the Default bell schedule.") },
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
