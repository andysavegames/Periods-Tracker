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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.NotesDraftStore
import com.example.data.PeriodSheetDraft
import com.example.domain.IndianSchoolSubjectCatalog
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.ui.PeriodEditTarget
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import kotlinx.coroutines.delay
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodEditSheet(
    appData: AppData,
    target: PeriodEditTarget,
    initialDraft: PeriodSheetDraft? = null,
    onAutoSaveDraft: (noteText: String, topicText: String) -> Unit = { _, _ -> },
    onClearDraft: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (newText: String, permanent: Boolean, note: String, newTopic: String) -> Unit,
    onMarkFree: (permanent: Boolean, note: String) -> Unit,
    onSwapWith: (otherPeriodIndex: Int, permanent: Boolean) -> Unit,
    onUndoDayChange: () -> Unit,
    onDone: (effectiveText: String, note: String, newTopic: String) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialText = remember(appData, target) {
        ScheduleEngine.effectivePeriodText(appData, target.date, target.periodIndex)
    }
    val effectiveNoteInfo = remember(appData, target) {
        ScheduleEngine.effectivePeriodNoteInfo(appData, target.date, target.periodIndex)
    }
    val initialNote = effectiveNoteInfo?.text.orEmpty()
    val isEdited = ScheduleEngine.isPeriodEdited(appData, target.date, target.periodIndex)

    val hasRestorableDraft = remember(target) {
        initialDraft != null && (
            (initialDraft.noteText.isNotEmpty() && initialDraft.noteText != initialNote) ||
                initialDraft.topicText.isNotBlank()
            )
    }

    val initialSplit = remember(target, initialText) {
        IndianSchoolSubjectCatalog.splitSubjectAndClass(initialText)
    }
    var subjectInput by remember(target, initialText) { mutableStateOf(initialSplit.first) }
    var classInput by remember(target, initialText) { mutableStateOf(initialSplit.second) }
    val periodText = IndianSchoolSubjectCatalog.combineSubjectAndClass(subjectInput, classInput)
    var permanent by remember(target) { mutableStateOf(target.defaultPermanent) }
    var noteText by remember(target) {
        mutableStateOf(
            if (hasRestorableDraft && initialDraft!!.noteText.isNotEmpty()) initialDraft.noteText else initialNote
        )
    }
    var topicInput by remember(target) {
        mutableStateOf(if (hasRestorableDraft) initialDraft!!.topicText else "")
    }
    var lastPersistedNote by remember(target) { mutableStateOf(noteText) }
    var lastPersistedTopic by remember(target) { mutableStateOf(topicInput) }
    var savedAtMillis by remember(target) {
        mutableLongStateOf(if (hasRestorableDraft) initialDraft!!.savedAtMillis else 0L)
    }
    var isRestored by remember(target) { mutableStateOf(hasRestorableDraft) }
    var suppressDisposeFlush by remember(target) { mutableStateOf(false) }
    var swapDropdownExpanded by remember { mutableStateOf(false) }

    val hasUnsavedDraftChanges = noteText != initialNote || topicInput.isNotBlank()
    val isDraftDirty = noteText != lastPersistedNote || topicInput != lastPersistedTopic

    // If the note field still holds the untouched carried-forward topic from the last class,
    // persist empty pn so future topics continue carrying forward automatically.
    fun resolvedManualNoteToPersist(): String {
        return if (effectiveNoteInfo?.isFromTopicCarryForward == true && noteText == initialNote) {
            ""
        } else {
            noteText
        }
    }

    fun flushDraftNow() {
        if (suppressDisposeFlush) return
        if (!hasUnsavedDraftChanges) {
            if (savedAtMillis > 0L || lastPersistedNote != initialNote || lastPersistedTopic.isNotBlank()) {
                onClearDraft()
            }
            lastPersistedNote = noteText
            lastPersistedTopic = topicInput
            savedAtMillis = 0L
            isRestored = false
        } else {
            onAutoSaveDraft(noteText, topicInput)
            lastPersistedNote = noteText
            lastPersistedTopic = topicInput
            savedAtMillis = System.currentTimeMillis()
            isRestored = false
        }
    }

    val latestFlush by rememberUpdatedState { flushDraftNow() }
    val latestIsDirty by rememberUpdatedState(isDraftDirty)

    LaunchedEffect(noteText, topicInput) {
        if (!isDraftDirty) return@LaunchedEffect
        delay(NotesDraftStore.AUTO_SAVE_DEBOUNCE_MS)
        flushDraftNow()
    }

    LaunchedEffect(target) {
        while (true) {
            delay(NotesDraftStore.AUTO_SAVE_PERIODIC_MS)
            if (latestIsDirty) {
                latestFlush()
            }
        }
    }

    DisposableEffect(lifecycleOwner, target) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (latestIsDirty) latestFlush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (latestIsDirty) latestFlush()
        }
    }

    val roman = DefaultSeedData.ROMAN_PERIODS.getOrElse(target.periodIndex) { "${target.periodIndex + 1}" }
    val weekdayName = target.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val activeClassKey = ScheduleEngine.classKey(periodText)
    val recentTopics = remember(appData, activeClassKey) {
        if (activeClassKey.isEmpty()) emptyList() else appData.tp[activeClassKey].orEmpty().take(3)
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (isDraftDirty) flushDraftNow()
            onDismiss()
        },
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

            // Separate Subject & Class/Section inputs with Indian Class 1–12 quick-tap chips
            SubjectAndClassFields(
                subjectValue = subjectInput,
                onSubjectChange = { subjectInput = it },
                classValue = classInput,
                onClassChange = { classInput = it },
                subjectTestTag = "edit_period_subject_input",
                classTestTag = "edit_period_class_input",
                chipTagPrefix = "edit_subject_chip"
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
                        suppressDisposeFlush = true
                        onClearDraft()
                        onSave(periodText, permanent, resolvedManualNoteToPersist(), topicInput)
                        topicInput = ""
                        lastPersistedNote = noteText
                        lastPersistedTopic = ""
                        savedAtMillis = 0L
                        isRestored = false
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
                        suppressDisposeFlush = true
                        onClearDraft()
                        subjectInput = ""
                        classInput = ""
                        onMarkFree(permanent, resolvedManualNoteToPersist())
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
                            suppressDisposeFlush = true
                            onClearDraft()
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

            // One-day note field (auto-populated from latest Topic covered today when no manual note exists)
            val noteFieldLabel = if (effectiveNoteInfo?.isFromTopicCarryForward == true && noteText == initialNote) {
                val datePart = effectiveNoteInfo.sourceDateStamp?.let { " ($it)" }.orEmpty()
                "Note for this day • from last topic$datePart"
            } else {
                "Note for this day (optional)"
            }
            OutlinedTextField(
                value = noteText,
                onValueChange = {
                    suppressDisposeFlush = false
                    noteText = it
                },
                label = { Text(noteFieldLabel) },
                placeholder = { Text("e.g., Bring lab keys") },
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_period_note_input")
            )

            // Topic covered field (auto-carries forward into Note for this day for the next class)
            OutlinedTextField(
                value = topicInput,
                onValueChange = {
                    suppressDisposeFlush = false
                    topicInput = it
                },
                label = { Text("Topic covered today (next class note)") },
                placeholder = {
                    Text(
                        if (activeClassKey.isNotEmpty()) "Auto-shows in Note for next $activeClassKey class"
                        else "Enter a class name above to log topics"
                    )
                },
                enabled = activeClassKey.isNotEmpty(),
                maxLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_topic_covered_input")
            )

            // Live draft auto-save indicator & one-tap discard
            DraftAutoSaveStatusRow(
                isRestored = isRestored,
                isDirty = isDraftDirty && hasUnsavedDraftChanges,
                savedAtMillis = savedAtMillis,
                use24h = appData.h24,
                hasDraft = hasUnsavedDraftChanges,
                onDiscardDraft = {
                    noteText = initialNote
                    topicInput = ""
                    lastPersistedNote = initialNote
                    lastPersistedTopic = ""
                    savedAtMillis = 0L
                    isRestored = false
                    onClearDraft()
                },
                testTagPrefix = "period_sheet_draft"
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
                    suppressDisposeFlush = true
                    onClearDraft()
                    val trimmedNew = periodText.trim()
                    val manualNote = resolvedManualNoteToPersist()
                    if (trimmedNew != initialText.trim()) {
                        onSave(periodText, permanent, manualNote, topicInput)
                        onDismiss()
                    } else {
                        onDone(periodText, manualNote, topicInput)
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
