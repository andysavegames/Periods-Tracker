package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.ui.PeriodEditTarget
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodEditSheet(
    appData: AppData,
    target: PeriodEditTarget,
    onDismiss: () -> Unit,
    onSave: (newText: String, permanent: Boolean, note: String, newTopic: String) -> Unit,
    onMarkFree: (permanent: Boolean, note: String) -> Unit,
    onSwapWith: (otherPeriodIndex: Int, permanent: Boolean) -> Unit,
    onUndoDayChange: () -> Unit,
    onDone: (effectiveText: String, note: String, newTopic: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialText = remember(appData, target) {
        ScheduleEngine.effectivePeriodText(appData, target.date, target.periodIndex)
    }
    val initialNote = remember(appData, target) {
        ScheduleEngine.periodNote(appData, target.date, target.periodIndex).orEmpty()
    }
    val isEdited = ScheduleEngine.isPeriodEdited(appData, target.date, target.periodIndex)

    var periodText by remember(target, initialText) { mutableStateOf(initialText) }
    var permanent by remember(target) { mutableStateOf(target.defaultPermanent) }
    var noteText by remember(target, initialNote) { mutableStateOf(initialNote) }
    var topicInput by remember(target) { mutableStateOf("") }
    var swapDropdownExpanded by remember { mutableStateOf(false) }

    val roman = DefaultSeedData.ROMAN_PERIODS.getOrElse(target.periodIndex) { "${target.periodIndex + 1}" }
    val weekdayName = target.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val activeClassKey = ScheduleEngine.classKey(periodText)
    val recentTopics = remember(appData, activeClassKey) {
        if (activeClassKey.isEmpty()) emptyList() else appData.tp[activeClassKey].orEmpty().take(3)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Period $roman • $weekdayName (${ScheduleEngine.formatDaySelectorSubtitle(target.date)})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Period text input
            OutlinedTextField(
                value = periodText,
                onValueChange = { periodText = it },
                label = { Text("Subject and class (e.g., COMPUTER 5A)") },
                placeholder = { Text("Leave blank for free period") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_period_text_input")
            )

            // Scope choice
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Apply change to",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = !permanent,
                        onClick = { permanent = false },
                        label = { Text("This day only") },
                        modifier = Modifier.testTag("scope_this_day_chip")
                    )
                    FilterChip(
                        selected = permanent,
                        onClick = { permanent = true },
                        label = { Text("Every $weekdayName (permanent)") },
                        modifier = Modifier.testTag("scope_permanent_chip")
                    )
                }
            }

            // Primary actions: Save, Mark free
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        onSave(periodText, permanent, noteText, topicInput)
                        topicInput = ""
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_save_button")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        periodText = ""
                        onMarkFree(permanent, noteText)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_mark_free_button")
                ) {
                    Text("Mark free")
                }
            }

            // Swap with + Undo day change
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { swapDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("edit_swap_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Swap with")
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null
                        )
                    }
                    DropdownMenu(
                        expanded = swapDropdownExpanded,
                        onDismissRequest = { swapDropdownExpanded = false }
                    ) {
                        for (idx in 0 until 8) {
                            if (idx == target.periodIndex) continue
                            val pRoman = DefaultSeedData.ROMAN_PERIODS[idx]
                            val otherText = ScheduleEngine.effectivePeriodText(appData, target.date, idx)
                                .ifBlank { "Free period" }
                            DropdownMenuItem(
                                text = { Text("Period $pRoman: $otherText") },
                                onClick = {
                                    swapDropdownExpanded = false
                                    onSwapWith(idx, permanent)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }

                if (isEdited) {
                    TextButton(
                        onClick = {
                            onUndoDayChange()
                            onDismiss()
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("edit_undo_day_change_button")
                    ) {
                        Text("Undo day change")
                    }
                }
            }

            HorizontalDivider()

            // One-day note field
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Note for this day (optional)") },
                placeholder = { Text("e.g., Bring lab keys") },
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_period_note_input")
            )

            // Topic covered field
            OutlinedTextField(
                value = topicInput,
                onValueChange = { topicInput = it },
                label = { Text("Topic covered today") },
                placeholder = {
                    Text(
                        if (activeClassKey.isNotEmpty()) "Logged for $activeClassKey when you tap Done"
                        else "Enter a class name above to log topics"
                    )
                },
                enabled = activeClassKey.isNotEmpty(),
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_topic_covered_input")
            )

            // Latest 3 topics for this class key
            if (recentTopics.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Recent topics for $activeClassKey",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        recentTopics.forEach { entry ->
                            Text(
                                text = "• ${entry.d}: ${entry.t}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Done button (persists note & logs topic if typed, plus saves any text edit if changed)
            Button(
                onClick = {
                    val trimmedNew = periodText.trim()
                    if (trimmedNew != initialText.trim()) {
                        onSave(periodText, permanent, noteText, topicInput)
                        onDismiss()
                    } else {
                        onDone(periodText, noteText, topicInput)
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("edit_done_button")
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
