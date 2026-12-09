package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.NotesDraftStore
import com.example.data.NotesDraftStoreState
import com.example.data.RecoverableNotesDraft
import com.example.domain.ExportableClassNotes
import com.example.domain.ExportableDayReminder
import com.example.domain.GradeNotesGroup
import com.example.domain.NotesExportFormat
import com.example.domain.NotesExporter
import com.example.domain.NotesHierarchyBuilder
import com.example.domain.NotesPdfAndZipExporter
import com.example.domain.SavedNotesFilter
import com.example.domain.ScheduleEngine
import com.example.domain.SectionNotesGroup
import com.example.domain.SubjectNotesEntry
import com.example.domain.SyllabusSyncEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.model.TopicEntry
import com.example.ui.components.AddClassTopicDialog
import com.example.ui.components.BulkDeleteNotesConfirmDialog
import com.example.ui.components.EditClassTopicDialog
import com.example.ui.components.ExportNotesDialog
import com.example.ui.components.ManageHiddenNotesDialog
import com.example.ui.components.SyllabusSyncView
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.WeekGridBorderDark
import com.example.ui.theme.WeekGridBorderLight
import java.time.LocalDate

private data class TodayPeriodNoteItem(
    val periodIndex: Int,
    val periodRoman: String,
    val periodText: String,
    val note: String
)

private sealed interface TopicDialogState {
    data class AddTopic(val preselectedClassKey: String?) : TopicDialogState
    data class EditTopic(val classKey: String, val index: Int, val currentText: String, val dateLabel: String) : TopicDialogState
}

@Composable
fun NotesScreen(
    appData: AppData,
    today: LocalDate,
    onAddTopic: (classKey: String, topicText: String) -> Unit,
    onUpdateTopic: (classKey: String, index: Int, newText: String) -> Unit,
    onDeleteTopic: (classKey: String, index: Int) -> Unit,
    onDeleteSelectedTopics: (selections: Map<String, Set<Int>>) -> Unit,
    onHideGrade: (gradeKey: String) -> Unit,
    onUnhideGrade: (gradeKey: String) -> Unit,
    onHideSection: (sectionKey: String) -> Unit,
    onUnhideSection: (sectionKey: String) -> Unit,
    onHideSubject: (subjectKey: String) -> Unit,
    onUnhideSubject: (subjectKey: String) -> Unit,
    onHideKey: (classKey: String) -> Unit,
    onUnhideKey: (classKey: String) -> Unit,
    onUnhideAllNotes: () -> Unit,
    onSaveExportFile: (suggestedFileName: String, mimeType: String, bytes: ByteArray) -> Unit,
    onShareExportFile: (fileName: String, mimeType: String, subject: String, bytes: ByteArray) -> Unit,
    onShareNotesText: (subject: String, content: String) -> Unit,
    draftState: NotesDraftStoreState = NotesDraftStoreState(),
    onAutoSaveAddDraft: (preselectedClassKey: String?, classKey: String, topicText: String) -> Unit = { _, _, _ -> },
    onClearAddDraft: (preselectedClassKey: String?) -> Unit = {},
    onAutoSaveEditDraft: (classKey: String, index: Int, dateLabel: String, topicText: String) -> Unit = { _, _, _, _ -> },
    onClearEditDraft: () -> Unit = {},
    onSaveSyllabusTrack: (grade: String, subject: String, sections: List<String>) -> Unit = { _, _, _ -> },
    onDeleteSyllabusTrack: (trackKey: String) -> Unit = {},
    onAddSyllabusChapters: (trackKey: String, rawTitles: List<String>) -> Unit = { _, _ -> },
    onToggleSyllabusChapterSection: (trackKey: String, chapterId: String, section: String) -> Unit = { _, _, _ -> },
    onDeleteSyllabusChapter: (trackKey: String, chapterId: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var notesSubTab by remember { mutableStateOf(0) } // 0 = Class Notes, 1 = Syllabus Sync
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(SavedNotesFilter.ALL) }
    var dialogState by remember { mutableStateOf<TopicDialogState?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportSelectedOnly by remember { mutableStateOf(false) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showManageHiddenDialog by remember { mutableStateOf(false) }

    // Multi-select state: maps classKey -> selected topic indices
    var isSelectMode by remember { mutableStateOf(false) }
    val selectedNotes = remember { mutableStateMapOf<String, Set<Int>>() }

    val collapsedGrades = remember { mutableStateMapOf<String, Boolean>() }
    val expandedHistoryKeys = remember { mutableStateMapOf<String, Boolean>() }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cardBorderColor = if (isDark) WeekGridBorderDark else WeekGridBorderLight

    val hierarchy = remember(
        appData.tt,
        appData.ov,
        appData.tp,
        appData.hiddenNoteGrades,
        appData.hiddenNoteSections,
        appData.hiddenNoteSubjects,
        appData.hiddenNoteKeys,
        today,
        activeFilter,
        searchQuery
    ) {
        NotesHierarchyBuilder.build(
            appData = appData,
            today = today,
            filter = activeFilter,
            searchQuery = searchQuery
        )
    }

    val visibleEntries = hierarchy.flattenedVisibleEntries

    // Keep selection indices valid whenever underlying notes change
    LaunchedEffect(visibleEntries) {
        val validByKey = visibleEntries.associate { it.classKey to it.topics.indices.toSet() }
        val keysToRemove = selectedNotes.keys.filter { it !in validByKey }
        keysToRemove.forEach { selectedNotes.remove(it) }
        selectedNotes.keys.toList().forEach { key ->
            val validIndices = validByKey[key].orEmpty()
            val cleaned = selectedNotes[key].orEmpty().intersect(validIndices)
            if (cleaned.isEmpty()) selectedNotes.remove(key) else selectedNotes[key] = cleaned
        }
        if (visibleEntries.isEmpty() && isSelectMode) {
            isSelectMode = false
        }
    }

    // Back button exits Select Mode or returns from Syllabus Sync to Class Notes
    BackHandler(enabled = isSelectMode || notesSubTab == 1) {
        if (isSelectMode) {
            isSelectMode = false
            selectedNotes.clear()
        } else {
            notesSubTab = 0
        }
    }

    val outOfSyncSyllabusCount = remember(appData.syllabus) {
        appData.syllabus.count { !SyllabusSyncEngine.analyzeTrack(it).isInSync }
    }

    val totalVisibleNoteCount = visibleEntries.sumOf { it.topics.size }
    val selectedNoteCount = selectedNotes.values.sumOf { it.size }
    val selectedClassCount = selectedNotes.count { it.value.isNotEmpty() }
    val allVisibleSelected = totalVisibleNoteCount > 0 && selectedNoteCount >= totalVisibleNoteCount

    fun toggleSingleNote(classKey: String, index: Int) {
        val current = selectedNotes[classKey].orEmpty()
        val updated = if (index in current) current - index else current + index
        if (updated.isEmpty()) selectedNotes.remove(classKey) else selectedNotes[classKey] = updated
    }

    fun toggleSubjectAll(entry: SubjectNotesEntry) {
        val allIndices = entry.topics.indices.toSet()
        val current = selectedNotes[entry.classKey].orEmpty()
        if (current.size == allIndices.size && allIndices.isNotEmpty()) {
            selectedNotes.remove(entry.classKey)
        } else {
            selectedNotes[entry.classKey] = allIndices
        }
    }

    fun toggleGradeAll(gradeGroup: GradeNotesGroup) {
        val entries = gradeGroup.sections.flatMap { it.entries }
        val allAlreadySelected = entries.isNotEmpty() && entries.all { entry ->
            selectedNotes[entry.classKey].orEmpty().size == entry.topics.size
        }
        entries.forEach { entry ->
            if (allAlreadySelected) {
                selectedNotes.remove(entry.classKey)
            } else {
                selectedNotes[entry.classKey] = entry.topics.indices.toSet()
            }
        }
    }

    fun toggleSelectAllVisible() {
        if (allVisibleSelected) {
            selectedNotes.clear()
        } else {
            visibleEntries.forEach { entry ->
                selectedNotes[entry.classKey] = entry.topics.indices.toSet()
            }
        }
    }

    // One-day period reminders saved for today
    val todayPeriodNotes = remember(appData.pn, appData.tt, appData.ov, today) {
        (0 until 8).mapNotNull { pIdx ->
            val note = ScheduleEngine.periodNote(appData, today, pIdx) ?: return@mapNotNull null
            val raw = ScheduleEngine.effectivePeriodText(appData, today, pIdx)
            TodayPeriodNoteItem(
                periodIndex = pIdx,
                periodRoman = DefaultSeedData.ROMAN_PERIODS.getOrElse(pIdx) { "${pIdx + 1}" },
                periodText = raw.ifBlank { "Free period" },
                note = note
            )
        }
    }

    val canExportAll = visibleEntries.isNotEmpty() || todayPeriodNotes.isNotEmpty()

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!isSelectMode) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, cardBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val notesActive = notesSubTab == 0
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (notesActive) MaterialTheme.colorScheme.surface else Color.Transparent,
                        shadowElevation = if (notesActive) 1.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { notesSubTab = 0 }
                            .testTag("notes_subtab_class_notes")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Class Notes",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (notesActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (notesActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val syllabusActive = notesSubTab == 1
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (syllabusActive) MaterialTheme.colorScheme.surface else Color.Transparent,
                        shadowElevation = if (syllabusActive) 1.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { notesSubTab = 1 }
                            .testTag("notes_subtab_syllabus_sync")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Syllabus Sync",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (syllabusActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (syllabusActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (outOfSyncSyllabusCount > 0) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BusYellow
                                ) {
                                    Text(
                                        text = outOfSyncSyllabusCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellowDarkInk,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (notesSubTab == 1 && !isSelectMode) {
            SyllabusSyncView(
                appData = appData,
                onSaveTrack = onSaveSyllabusTrack,
                onDeleteTrack = onDeleteSyllabusTrack,
                onAddChapters = onAddSyllabusChapters,
                onToggleChapterSection = onToggleSyllabusChapterSection,
                onDeleteChapter = onDeleteSyllabusChapter,
                modifier = Modifier.weight(1f)
            )
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .testTag("notes_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = if (isSelectMode) 96.dp else 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
            // Header Summary Banner OR Select Mode Toolbar
            item(key = "notes_header") {
                if (isSelectMode) {
                    SelectModeHeaderCard(
                        selectedNoteCount = selectedNoteCount,
                        totalVisibleNoteCount = totalVisibleNoteCount,
                        allSelected = allVisibleSelected,
                        onToggleSelectAll = { toggleSelectAllVisible() },
                        onExitSelectMode = {
                            isSelectMode = false
                            selectedNotes.clear()
                        }
                    )
                } else {
                    NotesHeaderCard(
                        gradeCount = hierarchy.gradeGroups.size,
                        totalSavedCount = hierarchy.totalSavedEntriesCount,
                        visibleSavedCount = hierarchy.visibleSavedEntriesCount,
                        hiddenSavedCount = hierarchy.hiddenSavedEntriesCount,
                        canSelect = visibleEntries.isNotEmpty(),
                        canExport = canExportAll,
                        onAddNote = { dialogState = TopicDialogState.AddTopic(preselectedClassKey = null) },
                        onEnterSelectMode = {
                            isSelectMode = true
                            selectedNotes.clear()
                        },
                        onExportClick = {
                            exportSelectedOnly = false
                            showExportDialog = true
                        }
                    )
                }
            }

            // Unsaved auto-saved draft recovery banner
            val recoverableDraft = draftState.mostRecentNotesTabDraft()
            if (recoverableDraft != null && !isSelectMode) {
                item(key = "notes_recovered_draft_banner") {
                    RecoveredDraftBannerCard(
                        draft = recoverableDraft,
                        use24h = appData.h24,
                        onResume = {
                            when (recoverableDraft) {
                                is RecoverableNotesDraft.Add -> {
                                    dialogState = TopicDialogState.AddTopic(
                                        preselectedClassKey = recoverableDraft.draft.scopeKey.ifBlank { null }
                                    )
                                }
                                is RecoverableNotesDraft.Edit -> {
                                    val editDraft = recoverableDraft.draft
                                    val existing = appData.tp[editDraft.classKey]?.getOrNull(editDraft.topicIndex)
                                    if (existing != null) {
                                        dialogState = TopicDialogState.EditTopic(
                                            classKey = editDraft.classKey,
                                            index = editDraft.topicIndex,
                                            currentText = existing.t,
                                            dateLabel = existing.d
                                        )
                                    } else {
                                        // Original entry was deleted; convert cleanly to a new note draft
                                        onClearEditDraft()
                                        onAutoSaveAddDraft(null, editDraft.classKey, editDraft.topicText)
                                        dialogState = TopicDialogState.AddTopic(preselectedClassKey = null)
                                    }
                                }
                            }
                        },
                        onDiscard = {
                            when (recoverableDraft) {
                                is RecoverableNotesDraft.Add -> {
                                    onClearAddDraft(recoverableDraft.draft.scopeKey.ifBlank { null })
                                }
                                is RecoverableNotesDraft.Edit -> {
                                    onClearEditDraft()
                                }
                            }
                        }
                    )
                }
            }

            // Search, Filter & Manage Hidden Row
            if (hierarchy.totalSavedEntriesCount > 0 || hierarchy.totalHiddenRulesCount > 0) {
                item(key = "notes_search_and_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("Search Class 5, Section A, subject, or topic…") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search notes"
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear search"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notes_search_input")
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(SavedNotesFilter.entries) { filter ->
                                val selected = activeFilter == filter
                                val count = when (filter) {
                                    SavedNotesFilter.ALL -> hierarchy.visibleSavedEntriesCount
                                    SavedNotesFilter.TODAY -> hierarchy.visibleTodayEntriesCount
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { activeFilter = filter },
                                    label = { Text("${filter.label} ($count)") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BusYellow,
                                        selectedLabelColor = BusYellowDarkInk
                                    ),
                                    modifier = Modifier.testTag("notes_filter_${filter.name.lowercase()}")
                                )
                            }

                            if (hierarchy.totalHiddenRulesCount > 0) {
                                item(key = "manage_hidden_chip") {
                                    FilterChip(
                                        selected = false,
                                        onClick = { showManageHiddenDialog = true },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.VisibilityOff,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text("Manage hidden (${hierarchy.totalHiddenRulesCount})") },
                                        modifier = Modifier.testTag("notes_manage_hidden_chip")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Today's one-day period reminders (hidden in Select Mode to keep focus on selectable class notes)
            if (todayPeriodNotes.isNotEmpty() && searchQuery.isBlank() && !isSelectMode) {
                item(key = "today_period_reminders") {
                    TodayPeriodRemindersCard(reminders = todayPeriodNotes)
                }
            }

            // Saved-only Class -> Section -> Subject Hierarchy OR Empty State
            if (hierarchy.gradeGroups.isEmpty()) {
                item(key = "notes_empty") {
                    NotesEmptyStateCard(
                        totalSavedCount = hierarchy.totalSavedEntriesCount,
                        visibleSavedCount = hierarchy.visibleSavedEntriesCount,
                        totalHiddenRulesCount = hierarchy.totalHiddenRulesCount,
                        searchQuery = searchQuery,
                        activeFilter = activeFilter,
                        borderColor = cardBorderColor,
                        onAddNote = { dialogState = TopicDialogState.AddTopic(preselectedClassKey = null) },
                        onOpenManageHidden = { showManageHiddenDialog = true },
                        onResetFilters = {
                            searchQuery = ""
                            activeFilter = SavedNotesFilter.ALL
                        }
                    )
                }
            } else {
                items(
                    items = hierarchy.gradeGroups,
                    key = { "grade_${it.gradeKey}" }
                ) { gradeGroup ->
                    val isGradeExpanded = isSelectMode || collapsedGrades[gradeGroup.gradeKey] != true
                    GradeNotesCard(
                        gradeGroup = gradeGroup,
                        isExpanded = isGradeExpanded,
                        isSelectMode = isSelectMode,
                        selectedNotes = selectedNotes,
                        expandedHistoryKeys = expandedHistoryKeys,
                        borderColor = cardBorderColor,
                        onToggleGradeExpand = {
                            collapsedGrades[gradeGroup.gradeKey] = isGradeExpanded
                        },
                        onToggleGradeSelection = { toggleGradeAll(gradeGroup) },
                        onToggleSubjectSelection = { entry -> toggleSubjectAll(entry) },
                        onToggleNoteSelection = { classKey, index -> toggleSingleNote(classKey, index) },
                        onLongPressNote = { classKey, index ->
                            if (!isSelectMode) {
                                isSelectMode = true
                                selectedNotes.clear()
                            }
                            toggleSingleNote(classKey, index)
                        },
                        onHideGrade = { onHideGrade(gradeGroup.gradeKey) },
                        onShareGrade = {
                            val exportItems = gradeGroup.sections.flatMap { sec ->
                                sec.entries.map { it.toExportable() }
                            }
                            val formatted = NotesExporter.formatFilteredLog(
                                teacherName = appData.teacher,
                                exportDate = today,
                                filterLabel = gradeGroup.gradeLabel,
                                searchQuery = "",
                                groups = exportItems
                            )
                            onShareNotesText("${gradeGroup.gradeLabel} — Teaching Notes", formatted)
                        },
                        onHideSection = onHideSection,
                        onShareSection = { section ->
                            val exportItems = section.entries.map { it.toExportable() }
                            val title = "${gradeGroup.gradeLabel}  •  ${section.sectionLabel}"
                            val formatted = NotesExporter.formatFilteredLog(
                                teacherName = appData.teacher,
                                exportDate = today,
                                filterLabel = title,
                                searchQuery = "",
                                groups = exportItems
                            )
                            onShareNotesText("$title — Teaching Notes", formatted)
                        },
                        onToggleHistoryExpand = { classKey ->
                            expandedHistoryKeys[classKey] = expandedHistoryKeys[classKey] != true
                        },
                        onLogNewTopic = { classKey ->
                            dialogState = TopicDialogState.AddTopic(preselectedClassKey = classKey)
                        },
                        onEditTopic = { classKey, idx, entry ->
                            dialogState = TopicDialogState.EditTopic(
                                classKey = classKey,
                                index = idx,
                                currentText = entry.t,
                                dateLabel = entry.d
                            )
                        },
                        onDeleteTopic = onDeleteTopic,
                        onShareEntry = { entry ->
                            val formatted = NotesExporter.formatSingleClassLog(
                                teacherName = appData.teacher,
                                exportDate = today,
                                group = entry.toExportable()
                            )
                            onShareNotesText("${entry.classKey} — Teaching Log", formatted)
                        },
                        onHideKey = onHideKey,
                        onHideSubject = onHideSubject
                    )
                }
            }
        }

        // Sticky Docked Bulk Action Bar in Select Mode
        androidx.compose.animation.AnimatedVisibility(
            visible = isSelectMode,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, cardBorderColor),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("notes_select_action_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            exportSelectedOnly = true
                            showExportDialog = true
                        },
                        enabled = selectedNoteCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("notes_bulk_export_button")
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedNoteCount > 0) "Export ($selectedNoteCount)" else "Export",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = { showBulkDeleteConfirm = true },
                        enabled = selectedNoteCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("notes_bulk_delete_button")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedNoteCount > 0) "Delete ($selectedNoteCount)" else "Delete",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        }
        }
    }

    // Multi-Format Export / Share Dialog (PDF, TXT, ZIP) for Selected OR All Visible Notes
    if (showExportDialog) {
        val targetGroups: List<ExportableClassNotes> = if (exportSelectedOnly) {
            visibleEntries.mapNotNull { entry ->
                val chosenIndices = selectedNotes[entry.classKey].orEmpty()
                if (chosenIndices.isEmpty()) return@mapNotNull null
                val chosenTopics = entry.topics.filterIndexed { idx, _ -> idx in chosenIndices }
                if (chosenTopics.isEmpty()) return@mapNotNull null
                ExportableClassNotes(
                    classKey = entry.classKey,
                    subject = entry.subject,
                    className = entry.className,
                    weekdayLabels = entry.weekdayLabels,
                    topics = chosenTopics
                )
            }
        } else {
            visibleEntries.map { it.toExportable() }
        }

        val targetReminders = if (!exportSelectedOnly && searchQuery.isBlank()) {
            todayPeriodNotes.map { r ->
                ExportableDayReminder(
                    periodRoman = r.periodRoman,
                    periodText = r.periodText,
                    note = r.note
                )
            }
        } else {
            emptyList()
        }

        val scopeLabel = if (exportSelectedOnly) {
            "Selected Notes"
        } else if (searchQuery.isNotBlank()) {
            "${activeFilter.label}  •  Search: \"${searchQuery.trim()}\""
        } else {
            activeFilter.label
        }

        val targetNoteCount = targetGroups.sumOf { it.topics.size }

        fun buildPayload(format: NotesExportFormat): ByteArray = when (format) {
            NotesExportFormat.TXT -> NotesExporter.formatFilteredLog(
                teacherName = appData.teacher,
                exportDate = today,
                filterLabel = scopeLabel,
                searchQuery = if (exportSelectedOnly) "" else searchQuery,
                groups = targetGroups,
                todayReminders = targetReminders
            ).toByteArray(Charsets.UTF_8)

            NotesExportFormat.PDF -> NotesPdfAndZipExporter.generateNotesPdfBytes(
                teacherName = appData.teacher,
                exportDate = today,
                scopeLabel = scopeLabel,
                groups = targetGroups,
                todayReminders = targetReminders
            )

            NotesExportFormat.ZIP -> NotesPdfAndZipExporter.buildNotesZipBytes(
                teacherName = appData.teacher,
                exportDate = today,
                scopeLabel = scopeLabel,
                groups = targetGroups,
                todayReminders = targetReminders
            )
        }

        ExportNotesDialog(
            title = if (exportSelectedOnly) "Export selected notes" else "Export class teaching notes",
            scopeLabel = scopeLabel,
            noteCount = targetNoteCount,
            classCount = targetGroups.size,
            exportDate = today,
            onDismiss = { showExportDialog = false },
            onSaveFile = { format ->
                showExportDialog = false
                val fileName = NotesPdfAndZipExporter.suggestedFileName(today, format)
                onSaveExportFile(fileName, format.mimeType, buildPayload(format))
                if (exportSelectedOnly) {
                    isSelectMode = false
                    selectedNotes.clear()
                }
            },
            onShareFile = { format ->
                showExportDialog = false
                val fileName = NotesPdfAndZipExporter.suggestedFileName(today, format)
                onShareExportFile(
                    fileName,
                    format.mimeType,
                    "Class Teaching Notes ($scopeLabel)",
                    buildPayload(format)
                )
                if (exportSelectedOnly) {
                    isSelectMode = false
                    selectedNotes.clear()
                }
            }
        )
    }

    // Bulk Delete Confirmation Dialog
    if (showBulkDeleteConfirm && selectedNoteCount > 0) {
        BulkDeleteNotesConfirmDialog(
            selectedNoteCount = selectedNoteCount,
            affectedClassCount = selectedClassCount,
            onDismiss = { showBulkDeleteConfirm = false },
            onConfirmDelete = {
                val snapshot = selectedNotes.mapValues { it.value.toSet() }
                showBulkDeleteConfirm = false
                isSelectMode = false
                selectedNotes.clear()
                onDeleteSelectedTopics(snapshot)
            }
        )
    }

    // Manage Hidden Classes / Sections / Subjects Dialog
    if (showManageHiddenDialog) {
        ManageHiddenNotesDialog(
            hiddenGrades = appData.hiddenNoteGrades,
            hiddenSections = appData.hiddenNoteSections,
            hiddenSubjects = appData.hiddenNoteSubjects,
            hiddenKeys = appData.hiddenNoteKeys,
            onUnhideGrade = onUnhideGrade,
            onUnhideSection = onUnhideSection,
            onUnhideSubject = onUnhideSubject,
            onUnhideKey = onUnhideKey,
            onUnhideAll = onUnhideAllNotes,
            onDismiss = { showManageHiddenDialog = false }
        )
    }

    // Add / Edit Topic Dialog
    when (val dlg = dialogState) {
        is TopicDialogState.AddTopic -> {
            AddClassTopicDialog(
                availableClasses = hierarchy.allTimetableClassKeys,
                preselectedClassKey = dlg.preselectedClassKey,
                initialDraft = draftState.getAddDraft(dlg.preselectedClassKey),
                use24h = appData.h24,
                onAutoSaveDraft = { classKey, text ->
                    onAutoSaveAddDraft(dlg.preselectedClassKey, classKey, text)
                },
                onDiscardDraft = {
                    onClearAddDraft(dlg.preselectedClassKey)
                },
                onDismiss = { dialogState = null },
                onSave = { selectedKey, text ->
                    val parsed = ScheduleEngine.parsePeriodText(selectedKey)
                    val gs = NotesHierarchyBuilder.parseGradeSection(parsed.className)
                    collapsedGrades[gs.gradeKey] = false
                    onClearAddDraft(dlg.preselectedClassKey)
                    onAddTopic(selectedKey, text)
                    dialogState = null
                }
            )
        }
        is TopicDialogState.EditTopic -> {
            EditClassTopicDialog(
                classKey = dlg.classKey,
                dateLabel = dlg.dateLabel,
                initialText = dlg.currentText,
                initialDraft = draftState.getEditDraft(dlg.classKey, dlg.index),
                use24h = appData.h24,
                onAutoSaveDraft = { text ->
                    onAutoSaveEditDraft(dlg.classKey, dlg.index, dlg.dateLabel, text)
                },
                onDiscardDraft = onClearEditDraft,
                onDismiss = { dialogState = null },
                onSave = { updatedText ->
                    onClearEditDraft()
                    onUpdateTopic(dlg.classKey, dlg.index, updatedText)
                    dialogState = null
                }
            )
        }
        null -> Unit
    }
}

@Composable
private fun RecoveredDraftBannerCard(
    draft: RecoverableNotesDraft,
    use24h: Boolean,
    onResume: () -> Unit,
    onDiscard: () -> Unit
) {
    val savedTime = NotesDraftStore.formatDraftTimestamp(draft.savedAtMillis, use24h)
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        ),
        border = BorderStroke(1.2.dp, BusYellow.copy(alpha = 0.85f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_recovered_draft_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unsaved draft auto-saved",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = buildString {
                            append(draft.classLabel)
                            if (savedTime.isNotEmpty()) {
                                append("  •  $savedTime")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = draft.previewText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onResume,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("notes_resume_draft_button")
                ) {
                    Text("Resume draft", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDiscard,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("notes_discard_draft_button")
                ) {
                    Text("Discard")
                }
            }
        }
    }
}

@Composable
private fun SelectModeHeaderCard(
    selectedNoteCount: Int,
    totalVisibleNoteCount: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onExitSelectMode: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_select_mode_header")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onExitSelectMode,
                        modifier = Modifier.testTag("notes_exit_select_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Exit select mode",
                            tint = Color.White
                        )
                    }
                    Column {
                        Text(
                            text = "$selectedNoteCount of $totalVisibleNoteCount selected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Tap classes, subjects, or individual notes",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }

                Surface(
                    onClick = onToggleSelectAll,
                    shape = RoundedCornerShape(10.dp),
                    color = if (allSelected) Color.White.copy(alpha = 0.16f) else BusYellow,
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("notes_select_all_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = null,
                            tint = if (allSelected) Color.White else BusYellowDarkInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (allSelected) "Clear" else "Select all",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (allSelected) Color.White else BusYellowDarkInk
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesHeaderCard(
    gradeCount: Int,
    totalSavedCount: Int,
    visibleSavedCount: Int,
    hiddenSavedCount: Int,
    canSelect: Boolean,
    canExport: Boolean,
    onAddNote: () -> Unit,
    onEnterSelectMode: () -> Unit,
    onExportClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = BusYellow,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Class Teaching Notes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    val subtitle = when {
                        totalSavedCount == 0 -> "Only classes with saved notes appear here"
                        else -> buildString {
                            append("$gradeCount ${if (gradeCount == 1) "class" else "classes"} visible")
                            append("  •  $visibleSavedCount saved ${if (visibleSavedCount == 1) "log" else "logs"}")
                            if (hiddenSavedCount > 0) {
                                append("  •  $hiddenSavedCount hidden")
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAddNote,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("notes_add_top_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add note",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Surface(
                        onClick = onEnterSelectMode,
                        enabled = canSelect,
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = if (canSelect) 0.14f else 0.06f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = if (canSelect) 0.25f else 0.12f)),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(48.dp)
                            .testTag("notes_select_mode_button")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckBox,
                                contentDescription = "Select multiple notes",
                                tint = if (canSelect) BusYellow else Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Select",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (canSelect) Color.White else Color.White.copy(alpha = 0.45f),
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        onClick = onExportClick,
                        enabled = canExport,
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = if (canExport) 0.14f else 0.06f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = if (canExport) 0.25f else 0.12f)),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(48.dp)
                            .testTag("notes_export_top_button")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Export or share class notes",
                                tint = if (canExport) BusYellow else Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Export",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (canExport) Color.White else Color.White.copy(alpha = 0.45f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayPeriodRemindersCard(reminders: List<TodayPeriodNoteItem>) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        ),
        border = BorderStroke(1.dp, MintCountdown.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Today's period notes & topics",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            reminders.forEach { item ->
                Text(
                    text = "Per ${item.periodRoman}  •  ${item.periodText}:  ${item.note}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@Composable
private fun NotesEmptyStateCard(
    totalSavedCount: Int,
    visibleSavedCount: Int,
    totalHiddenRulesCount: Int,
    searchQuery: String,
    activeFilter: SavedNotesFilter,
    borderColor: Color,
    onAddNote: () -> Unit,
    onOpenManageHidden: () -> Unit,
    onResetFilters: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (totalSavedCount > 0 && visibleSavedCount == 0) {
                    Icons.Default.VisibilityOff
                } else {
                    Icons.AutoMirrored.Filled.MenuBook
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp)
            )

            when {
                totalSavedCount == 0 -> {
                    Text(
                        text = "No class notes saved yet",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Classes appear here automatically once you save a note. For example, adding a note for COMPUTER 5A creates Class 5 → Section A.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onAddNote,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .height(48.dp)
                            .testTag("notes_empty_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add first note", fontWeight = FontWeight.Bold)
                    }
                }
                visibleSavedCount == 0 && totalHiddenRulesCount > 0 -> {
                    Text(
                        text = "All saved notes are currently hidden",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Your teaching notes are safely stored. Unhide any class, section, or subject anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onOpenManageHidden,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .height(48.dp)
                            .testTag("notes_empty_manage_hidden_button")
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Manage hidden ($totalHiddenRulesCount)", fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            "No matching saved notes found"
                        } else if (activeFilter == SavedNotesFilter.TODAY) {
                            "None of today's classes have visible saved notes"
                        } else {
                            "No notes match this filter"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(
                        onClick = onResetFilters,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .height(48.dp)
                            .testTag("notes_empty_clear_filter_button")
                    ) {
                        Text("Show all saved notes")
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeNotesCard(
    gradeGroup: GradeNotesGroup,
    isExpanded: Boolean,
    isSelectMode: Boolean,
    selectedNotes: Map<String, Set<Int>>,
    expandedHistoryKeys: Map<String, Boolean>,
    borderColor: Color,
    onToggleGradeExpand: () -> Unit,
    onToggleGradeSelection: () -> Unit,
    onToggleSubjectSelection: (SubjectNotesEntry) -> Unit,
    onToggleNoteSelection: (classKey: String, index: Int) -> Unit,
    onLongPressNote: (classKey: String, index: Int) -> Unit,
    onHideGrade: () -> Unit,
    onShareGrade: () -> Unit,
    onHideSection: (sectionKey: String) -> Unit,
    onShareSection: (SectionNotesGroup) -> Unit,
    onToggleHistoryExpand: (classKey: String) -> Unit,
    onLogNewTopic: (classKey: String) -> Unit,
    onEditTopic: (classKey: String, index: Int, entry: TopicEntry) -> Unit,
    onDeleteTopic: (classKey: String, index: Int) -> Unit,
    onShareEntry: (SubjectNotesEntry) -> Unit,
    onHideKey: (classKey: String) -> Unit,
    onHideSubject: (subjectKey: String) -> Unit
) {
    var showGradeMenu by remember { mutableStateOf(false) }

    val gradeEntries = gradeGroup.sections.flatMap { it.entries }
    val totalInGrade = gradeEntries.sumOf { it.topics.size }
    val selectedInGrade = gradeEntries.sumOf { selectedNotes[it.classKey].orEmpty().size }
    val gradeToggleState = when {
        selectedInGrade == 0 -> ToggleableState.Off
        selectedInGrade >= totalInGrade && totalInGrade > 0 -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isSelectMode && selectedInGrade > 0) 2.dp else if (gradeGroup.isScheduledToday) 1.5.dp else 1.dp,
            color = if ((isSelectMode && selectedInGrade > 0) || gradeGroup.isScheduledToday) BusYellow.copy(alpha = 0.82f) else borderColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_grade_card_${gradeGroup.gradeKey}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Expandable Class Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = if (isSelectMode) onToggleGradeSelection else onToggleGradeExpand)
                    .padding(start = if (isSelectMode) 6.dp else 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isSelectMode) {
                        TriStateCheckbox(
                            state = gradeToggleState,
                            onClick = onToggleGradeSelection,
                            colors = CheckboxDefaults.colors(
                                checkedColor = BusYellow,
                                checkmarkColor = BusYellowDarkInk
                            ),
                            modifier = Modifier.testTag("notes_select_grade_${gradeGroup.gradeKey}")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BusYellow
                    ) {
                        Text(
                            text = gradeGroup.gradeLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = BusYellowDarkInk,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val secCount = gradeGroup.sections.size
                            val noteCount = gradeGroup.totalNotesCount
                            Text(
                                text = "$secCount ${if (secCount == 1) "section" else "sections"}  •  $noteCount ${if (noteCount == 1) "note" else "notes"}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (gradeGroup.isScheduledToday) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "Today",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = gradeGroup.sections.joinToString("  •  ") { it.sectionLabel },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!isSelectMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            IconButton(
                                onClick = { showGradeMenu = true },
                                modifier = Modifier.testTag("notes_grade_menu_${gradeGroup.gradeKey}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Options for ${gradeGroup.gradeLabel}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            DropdownMenu(
                                expanded = showGradeMenu,
                                onDismissRequest = { showGradeMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Hide entire ${gradeGroup.gradeLabel}") },
                                    leadingIcon = {
                                        Icon(Icons.Default.VisibilityOff, contentDescription = null)
                                    },
                                    onClick = {
                                        showGradeMenu = false
                                        onHideGrade()
                                    },
                                    modifier = Modifier.testTag("menu_hide_grade_${gradeGroup.gradeKey}")
                                )
                                DropdownMenuItem(
                                    text = { Text("Share ${gradeGroup.gradeLabel} notes") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Share, contentDescription = null)
                                    },
                                    onClick = {
                                        showGradeMenu = false
                                        onShareGrade()
                                    }
                                )
                            }
                        }

                        IconButton(
                            onClick = onToggleGradeExpand,
                            modifier = Modifier.testTag("notes_grade_expand_${gradeGroup.gradeKey}")
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse ${gradeGroup.gradeLabel}" else "Expand ${gradeGroup.gradeLabel}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Expanded Sections List
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = borderColor.copy(alpha = 0.55f))
                    gradeGroup.sections.forEach { section ->
                        SectionNotesSubCard(
                            gradeLabel = gradeGroup.gradeLabel,
                            section = section,
                            isSelectMode = isSelectMode,
                            selectedNotes = selectedNotes,
                            expandedHistoryKeys = expandedHistoryKeys,
                            borderColor = borderColor,
                            onToggleSubjectSelection = onToggleSubjectSelection,
                            onToggleNoteSelection = onToggleNoteSelection,
                            onLongPressNote = onLongPressNote,
                            onHideSection = { onHideSection(section.sectionKey) },
                            onShareSection = { onShareSection(section) },
                            onToggleHistoryExpand = onToggleHistoryExpand,
                            onLogNewTopic = onLogNewTopic,
                            onEditTopic = onEditTopic,
                            onDeleteTopic = onDeleteTopic,
                            onShareEntry = onShareEntry,
                            onHideKey = onHideKey,
                            onHideSubject = onHideSubject
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionNotesSubCard(
    gradeLabel: String,
    section: SectionNotesGroup,
    isSelectMode: Boolean,
    selectedNotes: Map<String, Set<Int>>,
    expandedHistoryKeys: Map<String, Boolean>,
    borderColor: Color,
    onToggleSubjectSelection: (SubjectNotesEntry) -> Unit,
    onToggleNoteSelection: (classKey: String, index: Int) -> Unit,
    onLongPressNote: (classKey: String, index: Int) -> Unit,
    onHideSection: () -> Unit,
    onShareSection: () -> Unit,
    onToggleHistoryExpand: (classKey: String) -> Unit,
    onLogNewTopic: (classKey: String) -> Unit,
    onEditTopic: (classKey: String, index: Int, entry: TopicEntry) -> Unit,
    onDeleteTopic: (classKey: String, index: Int) -> Unit,
    onShareEntry: (SubjectNotesEntry) -> Unit,
    onHideKey: (classKey: String) -> Unit,
    onHideSubject: (subjectKey: String) -> Unit
) {
    var showSectionMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.72f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_section_card_${section.sectionKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = section.sectionLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (section.hasSectionToken) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = section.sectionKey,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    if (section.weekdayLabels.isNotEmpty()) {
                        Text(
                            text = section.weekdayLabels.joinToString("  •  "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!isSelectMode) {
                    Box {
                        IconButton(
                            onClick = { showSectionMenu = true },
                            modifier = Modifier.testTag("notes_section_menu_${section.sectionKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Options for $gradeLabel ${section.sectionLabel}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showSectionMenu,
                            onDismissRequest = { showSectionMenu = false }
                        ) {
                            if (section.hasSectionToken) {
                                DropdownMenuItem(
                                    text = { Text("Hide ${section.sectionLabel} (${section.sectionKey})") },
                                    leadingIcon = {
                                        Icon(Icons.Default.VisibilityOff, contentDescription = null)
                                    },
                                    onClick = {
                                        showSectionMenu = false
                                        onHideSection()
                                    },
                                    modifier = Modifier.testTag("menu_hide_section_${section.sectionKey}")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Share ${section.sectionLabel} notes") },
                                leadingIcon = {
                                    Icon(Icons.Default.Share, contentDescription = null)
                                },
                                onClick = {
                                    showSectionMenu = false
                                    onShareSection()
                                }
                            )
                        }
                    }
                }
            }

            section.entries.forEachIndexed { entryIndex, entry ->
                if (entryIndex > 0) {
                    HorizontalDivider(color = borderColor.copy(alpha = 0.45f))
                }
                SubjectNotesBlock(
                    entry = entry,
                    isSelectMode = isSelectMode,
                    selectedIndices = selectedNotes[entry.classKey].orEmpty(),
                    isHistoryExpanded = isSelectMode || expandedHistoryKeys[entry.classKey] == true,
                    borderColor = borderColor,
                    onToggleSubjectSelection = { onToggleSubjectSelection(entry) },
                    onToggleNoteSelection = { idx -> onToggleNoteSelection(entry.classKey, idx) },
                    onLongPressNote = { idx -> onLongPressNote(entry.classKey, idx) },
                    onToggleHistoryExpand = { onToggleHistoryExpand(entry.classKey) },
                    onLogNewTopic = { onLogNewTopic(entry.classKey) },
                    onEditTopic = { idx, topic -> onEditTopic(entry.classKey, idx, topic) },
                    onDeleteTopic = { idx -> onDeleteTopic(entry.classKey, idx) },
                    onShareEntry = { onShareEntry(entry) },
                    onHideKey = { onHideKey(entry.classKey) },
                    onHideSubject = { onHideSubject(entry.subjectKey) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubjectNotesBlock(
    entry: SubjectNotesEntry,
    isSelectMode: Boolean,
    selectedIndices: Set<Int>,
    isHistoryExpanded: Boolean,
    borderColor: Color,
    onToggleSubjectSelection: () -> Unit,
    onToggleNoteSelection: (index: Int) -> Unit,
    onLongPressNote: (index: Int) -> Unit,
    onToggleHistoryExpand: () -> Unit,
    onLogNewTopic: () -> Unit,
    onEditTopic: (index: Int, entry: TopicEntry) -> Unit,
    onDeleteTopic: (index: Int) -> Unit,
    onShareEntry: () -> Unit,
    onHideKey: () -> Unit,
    onHideSubject: () -> Unit
) {
    val latest = entry.topics.firstOrNull() ?: return
    val olderTopics = if (entry.topics.size > 1) entry.topics.drop(1) else emptyList()
    var showSubjectMenu by remember { mutableStateOf(false) }

    val subjectToggleState = when {
        selectedIndices.isEmpty() -> ToggleableState.Off
        selectedIndices.size >= entry.topics.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_subject_block_${entry.classKey}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Subject row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isSelectMode) Modifier.clickable(onClick = onToggleSubjectSelection) else Modifier
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isSelectMode) {
                    TriStateCheckbox(
                        state = subjectToggleState,
                        onClick = onToggleSubjectSelection,
                        colors = CheckboxDefaults.colors(
                            checkedColor = BusYellow,
                            checkmarkColor = BusYellowDarkInk
                        ),
                        modifier = Modifier.testTag("notes_select_subject_${entry.classKey}")
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.subject,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.weekdayLabels.isNotEmpty()) {
                        Text(
                            text = entry.weekdayLabels.joinToString("  •  "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!isSelectMode) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onShareEntry,
                        modifier = Modifier.testTag("notes_share_btn_${entry.classKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share notes for ${entry.classKey}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = onLogNewTopic)
                            .testTag("notes_log_btn_${entry.classKey}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Log topic for ${entry.classKey}",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Log",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showSubjectMenu = true },
                            modifier = Modifier.testTag("notes_entry_menu_${entry.classKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Hide options for ${entry.classKey}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showSubjectMenu,
                            onDismissRequest = { showSubjectMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Hide ${entry.classKey}") },
                                leadingIcon = {
                                    Icon(Icons.Default.VisibilityOff, contentDescription = null)
                                },
                                onClick = {
                                    showSubjectMenu = false
                                    onHideKey()
                                },
                                modifier = Modifier.testTag("menu_hide_key_${entry.classKey}")
                            )
                            DropdownMenuItem(
                                text = { Text("Hide all ${entry.subject} notes") },
                                leadingIcon = {
                                    Icon(Icons.Default.VisibilityOff, contentDescription = null)
                                },
                                onClick = {
                                    showSubjectMenu = false
                                    onHideSubject()
                                },
                                modifier = Modifier.testTag("menu_hide_subject_${entry.subjectKey}")
                            )
                        }
                    }
                }
            }
        }

        // Latest Taught Topic Spotlight (index 0)
        val latestSelected = 0 in selectedIndices
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isSelectMode && latestSelected) {
                BusYellow.copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surface
            },
            border = BorderStroke(
                width = if (isSelectMode && latestSelected) 1.5.dp else 1.dp,
                color = if (isSelectMode && latestSelected) BusYellow else borderColor.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        if (isSelectMode) onToggleNoteSelection(0)
                    },
                    onLongClick = { onLongPressNote(0) }
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (isSelectMode) 4.dp else 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (isSelectMode) {
                    Checkbox(
                        checked = latestSelected,
                        onCheckedChange = { onToggleNoteSelection(0) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = BusYellow,
                            checkmarkColor = BusYellowDarkInk
                        ),
                        modifier = Modifier.testTag("notes_select_item_${entry.classKey}_0")
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "PREVIOUS CLASS TAUGHT",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = latest.d,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = latest.t,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!isSelectMode) {
                    Row {
                        IconButton(onClick = { onEditTopic(0, latest) }) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit latest topic",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { onDeleteTopic(0) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete latest topic",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Earlier History
        if (olderTopics.isNotEmpty()) {
            if (!isSelectMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onToggleHistoryExpand)
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isHistoryExpanded) {
                                "Hide earlier history"
                            } else {
                                "View ${olderTopics.size} earlier ${if (olderTopics.size == 1) "entry" else "entries"}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Icon(
                        imageVector = if (isHistoryExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isHistoryExpanded) "Collapse history" else "Expand history",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isHistoryExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HorizontalDivider(color = borderColor.copy(alpha = 0.5f))
                    olderTopics.forEachIndexed { offset, topic ->
                        val actualIndex = offset + 1
                        val itemSelected = actualIndex in selectedIndices
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelectMode && itemSelected) {
                                BusYellow.copy(alpha = 0.12f)
                            } else {
                                Color.Transparent
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectMode) onToggleNoteSelection(actualIndex)
                                    },
                                    onLongClick = { onLongPressNote(actualIndex) }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSelectMode) {
                                    Checkbox(
                                        checked = itemSelected,
                                        onCheckedChange = { onToggleNoteSelection(actualIndex) },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = BusYellow,
                                            checkmarkColor = BusYellowDarkInk
                                        ),
                                        modifier = Modifier.testTag("notes_select_item_${entry.classKey}_$actualIndex")
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = topic.d,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = topic.t,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!isSelectMode) {
                                    IconButton(onClick = { onEditTopic(actualIndex, topic) }) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Edit topic",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteTopic(actualIndex) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete topic",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun SubjectNotesEntry.toExportable(): ExportableClassNotes = ExportableClassNotes(
    classKey = classKey,
    subject = subject,
    className = className,
    weekdayLabels = weekdayLabels,
    topics = topics
)
