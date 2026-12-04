package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AddNoteDraft
import com.example.data.EditNoteDraft
import com.example.data.NotesDraftStore
import com.example.domain.NotesExportFormat
import com.example.domain.NotesHierarchyBuilder
import com.example.domain.NotesPdfAndZipExporter
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.MintCountdown
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
internal fun DraftAutoSaveStatusRow(
    isRestored: Boolean,
    isDirty: Boolean,
    savedAtMillis: Long,
    use24h: Boolean,
    hasDraft: Boolean,
    onDiscardDraft: () -> Unit,
    discardLabel: String = "Discard",
    testTagPrefix: String = "notes_draft"
) {
    if (!hasDraft && !isDirty && savedAtMillis <= 0L) return

    val statusText = when {
        isDirty -> "Auto-saving draft…"
        savedAtMillis > 0L -> {
            val formatted = NotesDraftStore.formatDraftTimestamp(savedAtMillis, use24h)
            if (isRestored) "Restored draft  •  saved $formatted" else "Draft auto-saved at $formatted"
        }
        else -> "Draft auto-save active"
    }

    val icon = when {
        isDirty -> Icons.Default.EditNote
        isRestored -> Icons.Default.Restore
        else -> Icons.Default.CheckCircleOutline
    }

    val tint = when {
        isDirty -> MaterialTheme.colorScheme.primary
        isRestored -> MaterialTheme.colorScheme.tertiary
        else -> MintCountdown
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_status_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("${testTagPrefix}_status_text")
                )
            }
            if (hasDraft || savedAtMillis > 0L) {
                TextButton(
                    onClick = onDiscardDraft,
                    modifier = Modifier.testTag("${testTagPrefix}_discard_button")
                ) {
                    Text(
                        text = discardLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun AddClassTopicDialog(
    availableClasses: List<String>,
    preselectedClassKey: String?,
    initialDraft: AddNoteDraft? = null,
    use24h: Boolean = false,
    onAutoSaveDraft: (classKey: String, topicText: String) -> Unit = { _, _ -> },
    onDiscardDraft: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (classKey: String, topicText: String) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedClass by remember(preselectedClassKey) {
        mutableStateOf(
            preselectedClassKey
                ?: initialDraft?.classKey?.takeIf { it.isNotBlank() }
                ?: availableClasses.firstOrNull().orEmpty()
        )
    }
    var topicText by remember(preselectedClassKey) {
        mutableStateOf(initialDraft?.topicText.orEmpty())
    }
    var lastPersistedClass by remember(preselectedClassKey) {
        mutableStateOf(initialDraft?.classKey.orEmpty())
    }
    var lastPersistedTopic by remember(preselectedClassKey) {
        mutableStateOf(initialDraft?.topicText.orEmpty())
    }
    var savedAtMillis by remember(preselectedClassKey) {
        mutableLongStateOf(initialDraft?.savedAtMillis ?: 0L)
    }
    var isRestored by remember(preselectedClassKey) {
        mutableStateOf(initialDraft?.hasContent() == true)
    }
    var suppressDisposeFlush by remember(preselectedClassKey) { mutableStateOf(false) }

    val isDirty = topicText != lastPersistedTopic ||
        (topicText.isNotBlank() && selectedClass != lastPersistedClass)

    fun flushDraftNow() {
        if (suppressDisposeFlush) return
        if (topicText.isBlank()) {
            if (lastPersistedTopic.isNotBlank() || savedAtMillis > 0L) {
                onDiscardDraft()
            }
            lastPersistedClass = selectedClass
            lastPersistedTopic = ""
            savedAtMillis = 0L
            isRestored = false
        } else {
            onAutoSaveDraft(selectedClass, topicText)
            lastPersistedClass = selectedClass
            lastPersistedTopic = topicText
            savedAtMillis = System.currentTimeMillis()
            isRestored = false
        }
    }

    val latestFlush by rememberUpdatedState { flushDraftNow() }
    val latestIsDirty by rememberUpdatedState(isDirty)

    // Fast debounced auto-save shortly after typing pauses
    LaunchedEffect(selectedClass, topicText) {
        if (!isDirty) return@LaunchedEffect
        delay(NotesDraftStore.AUTO_SAVE_DEBOUNCE_MS)
        flushDraftNow()
    }

    // Periodic safety-net auto-save every 3 seconds during continuous typing
    LaunchedEffect(preselectedClassKey) {
        while (true) {
            delay(NotesDraftStore.AUTO_SAVE_PERIODIC_MS)
            if (latestIsDirty) {
                latestFlush()
            }
        }
    }

    // Immediate flush on app pause/background or unexpected dialog teardown
    DisposableEffect(lifecycleOwner, preselectedClassKey) {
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

    AlertDialog(
        onDismissRequest = {
            if (isDirty) flushDraftNow()
            onDismiss()
        },
        title = {
            Text(
                text = if (preselectedClassKey != null) "Log topic for $preselectedClassKey" else "Log class teaching note",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (preselectedClassKey == null) {
                    Text(
                        text = "Select class from timetable or type one:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (availableClasses.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(availableClasses) { clsKey ->
                                FilterChip(
                                    selected = selectedClass.equals(clsKey, ignoreCase = true),
                                    onClick = { selectedClass = clsKey },
                                    label = { Text(clsKey) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BusYellow,
                                        selectedLabelColor = BusYellowDarkInk
                                    )
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = selectedClass,
                        onValueChange = { selectedClass = it },
                        label = { Text("Subject & class (e.g., COMPUTER 5A)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notes_dialog_class_input")
                    )
                }

                OutlinedTextField(
                    value = topicText,
                    onValueChange = { topicText = it },
                    label = { Text("What did you teach in this class?") },
                    placeholder = { Text("e.g., Completed Ch. 4 Scratch Loops, gave lab task") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notes_dialog_topic_input")
                )

                DraftAutoSaveStatusRow(
                    isRestored = isRestored,
                    isDirty = isDirty,
                    savedAtMillis = savedAtMillis,
                    use24h = use24h,
                    hasDraft = topicText.isNotBlank(),
                    onDiscardDraft = {
                        topicText = ""
                        lastPersistedTopic = ""
                        savedAtMillis = 0L
                        isRestored = false
                        onDiscardDraft()
                    },
                    testTagPrefix = "add_note_draft"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    suppressDisposeFlush = true
                    onDiscardDraft()
                    onSave(selectedClass, topicText)
                },
                enabled = selectedClass.isNotBlank() && topicText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BusYellow,
                    contentColor = BusYellowDarkInk
                ),
                modifier = Modifier.testTag("notes_dialog_save_button")
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (isDirty) flushDraftNow()
                    onDismiss()
                },
                modifier = Modifier.testTag("notes_dialog_close_button")
            ) {
                Text(if (topicText.isNotBlank()) "Close" else "Cancel")
            }
        }
    )
}

@Composable
fun EditClassTopicDialog(
    classKey: String,
    dateLabel: String,
    initialText: String,
    initialDraft: EditNoteDraft? = null,
    use24h: Boolean = false,
    onAutoSaveDraft: (topicText: String) -> Unit = {},
    onDiscardDraft: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasInitialDraft = initialDraft?.hasContent() == true &&
        initialDraft.topicText.trim() != initialText.trim()

    var topicText by remember(classKey, dateLabel, initialText) {
        mutableStateOf(if (hasInitialDraft) initialDraft!!.topicText else initialText)
    }
    var lastPersistedTopic by remember(classKey, dateLabel, initialText) {
        mutableStateOf(if (hasInitialDraft) initialDraft!!.topicText else initialText)
    }
    var savedAtMillis by remember(classKey, dateLabel, initialText) {
        mutableLongStateOf(if (hasInitialDraft) initialDraft!!.savedAtMillis else 0L)
    }
    var isRestored by remember(classKey, dateLabel, initialText) {
        mutableStateOf(hasInitialDraft)
    }
    var suppressDisposeFlush by remember(classKey, dateLabel, initialText) { mutableStateOf(false) }

    val hasUncommittedEdit = topicText.trim() != initialText.trim()
    val isDirty = topicText != lastPersistedTopic

    fun flushDraftNow() {
        if (suppressDisposeFlush) return
        if (!hasUncommittedEdit || topicText.isBlank()) {
            if (savedAtMillis > 0L || lastPersistedTopic != initialText) {
                onDiscardDraft()
            }
            lastPersistedTopic = topicText
            savedAtMillis = 0L
            isRestored = false
        } else {
            onAutoSaveDraft(topicText)
            lastPersistedTopic = topicText
            savedAtMillis = System.currentTimeMillis()
            isRestored = false
        }
    }

    val latestFlush by rememberUpdatedState { flushDraftNow() }
    val latestIsDirty by rememberUpdatedState(isDirty)

    LaunchedEffect(topicText) {
        if (!isDirty) return@LaunchedEffect
        delay(NotesDraftStore.AUTO_SAVE_DEBOUNCE_MS)
        flushDraftNow()
    }

    LaunchedEffect(classKey, dateLabel, initialText) {
        while (true) {
            delay(NotesDraftStore.AUTO_SAVE_PERIODIC_MS)
            if (latestIsDirty) {
                latestFlush()
            }
        }
    }

    DisposableEffect(lifecycleOwner, classKey, dateLabel, initialText) {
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

    AlertDialog(
        onDismissRequest = {
            if (isDirty) flushDraftNow()
            onDismiss()
        },
        title = {
            Text(
                text = "Edit note  •  $classKey ($dateLabel)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = topicText,
                    onValueChange = { topicText = it },
                    label = { Text("Topic taught") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notes_edit_dialog_input")
                )

                DraftAutoSaveStatusRow(
                    isRestored = isRestored,
                    isDirty = isDirty && hasUncommittedEdit,
                    savedAtMillis = savedAtMillis,
                    use24h = use24h,
                    hasDraft = hasUncommittedEdit,
                    onDiscardDraft = {
                        topicText = initialText
                        lastPersistedTopic = initialText
                        savedAtMillis = 0L
                        isRestored = false
                        onDiscardDraft()
                    },
                    discardLabel = "Revert",
                    testTagPrefix = "edit_note_draft"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    suppressDisposeFlush = true
                    onDiscardDraft()
                    onSave(topicText)
                },
                enabled = topicText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BusYellow,
                    contentColor = BusYellowDarkInk
                ),
                modifier = Modifier.testTag("notes_edit_dialog_save_button")
            ) {
                Text("Update", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (isDirty) flushDraftNow()
                    onDismiss()
                },
                modifier = Modifier.testTag("notes_edit_dialog_close_button")
            ) {
                Text(if (hasUncommittedEdit) "Close" else "Cancel")
            }
        }
    )
}

@Composable
fun ExportNotesDialog(
    title: String,
    scopeLabel: String,
    noteCount: Int,
    classCount: Int,
    exportDate: LocalDate,
    onDismiss: () -> Unit,
    onSaveFile: (NotesExportFormat) -> Unit,
    onShareFile: (NotesExportFormat) -> Unit
) {
    var selectedFormat by remember { mutableStateOf(NotesExportFormat.PDF) }
    val suggestedName = remember(exportDate, selectedFormat) {
        NotesPdfAndZipExporter.suggestedFileName(exportDate, selectedFormat)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = scopeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$noteCount ${if (noteCount == 1) "note" else "notes"} across $classCount ${if (classCount == 1) "class" else "classes"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "File: $suggestedName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Text(
                    text = "Choose format",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val formats = listOf(
                    Triple(NotesExportFormat.PDF, Icons.Default.PictureAsPdf, "Printable A4 document with all notes"),
                    Triple(NotesExportFormat.TXT, Icons.Default.Description, "Lightweight plain text file"),
                    Triple(NotesExportFormat.ZIP, Icons.Default.FolderZip, "Per-class .txt files + one combined .pdf")
                )

                formats.forEach { (format, icon, subtitle) ->
                    val isSelected = selectedFormat == format
                    Surface(
                        onClick = { selectedFormat = format },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) BusYellow else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notes_export_format_${format.extension}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedFormat = format }
                            )
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = format.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = { onSaveFile(selectedFormat) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("notes_export_save_file_button")
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save .${selectedFormat.extension} to device", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = { onShareFile(selectedFormat) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("notes_export_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share .${selectedFormat.extension} via apps")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun BulkDeleteNotesConfirmDialog(
    selectedNoteCount: Int,
    affectedClassCount: Int,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Delete $selectedNoteCount selected ${if (selectedNoteCount == 1) "note" else "notes"}?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "This will permanently remove $selectedNoteCount ${if (selectedNoteCount == 1) "entry" else "entries"} across $affectedClassCount ${if (affectedClassCount == 1) "class" else "classes"}. Any class left with zero notes will disappear from the Notes tab.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("notes_bulk_delete_confirm_button")
            ) {
                Text("Delete", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("notes_bulk_delete_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ManageHiddenNotesDialog(
    hiddenGrades: List<String>,
    hiddenSections: List<String>,
    hiddenSubjects: List<String>,
    hiddenKeys: List<String>,
    onUnhideGrade: (String) -> Unit,
    onUnhideSection: (String) -> Unit,
    onUnhideSubject: (String) -> Unit,
    onUnhideKey: (String) -> Unit,
    onUnhideAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val totalCount = hiddenGrades.size + hiddenSections.size + hiddenSubjects.size + hiddenKeys.size

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.VisibilityOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Hidden from Notes",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            if (totalCount == 0) {
                Text(
                    text = "No classes, sections, or subjects are currently hidden. Use the menu on any card to hide items without deleting their saved notes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Hiding never deletes your teaching history. Tap Unhide to restore an item to the Notes tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (hiddenGrades.isNotEmpty()) {
                        HiddenGroupSection(
                            heading = "Hidden Classes",
                            items = hiddenGrades,
                            labelFor = { NotesHierarchyBuilder.formatGradeLabel(it) },
                            tagPrefix = "unhide_grade",
                            onUnhide = onUnhideGrade
                        )
                    }

                    if (hiddenSections.isNotEmpty()) {
                        HiddenGroupSection(
                            heading = "Hidden Sections",
                            items = hiddenSections,
                            labelFor = { NotesHierarchyBuilder.formatSectionLabel(it) },
                            tagPrefix = "unhide_section",
                            onUnhide = onUnhideSection
                        )
                    }

                    if (hiddenSubjects.isNotEmpty()) {
                        HiddenGroupSection(
                            heading = "Hidden Subjects (All Classes)",
                            items = hiddenSubjects,
                            labelFor = { it.uppercase() },
                            tagPrefix = "unhide_subject",
                            onUnhide = onUnhideSubject
                        )
                    }

                    if (hiddenKeys.isNotEmpty()) {
                        HiddenGroupSection(
                            heading = "Hidden Class Entries",
                            items = hiddenKeys,
                            labelFor = { it },
                            tagPrefix = "unhide_key",
                            onUnhide = onUnhideKey
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (totalCount > 0) {
                Button(
                    onClick = {
                        onUnhideAll()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier.testTag("manage_hidden_unhide_all_button")
                ) {
                    Text("Unhide all", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("manage_hidden_close_button")
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun HiddenGroupSection(
    heading: String,
    items: List<String>,
    labelFor: (String) -> String,
    tagPrefix: String,
    onUnhide: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = heading.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        items.forEach { rawItem ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = labelFor(rawItem),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { onUnhide(rawItem) },
                        modifier = Modifier.testTag("${tagPrefix}_$rawItem")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = "Unhide ${labelFor(rawItem)}",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Unhide", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
