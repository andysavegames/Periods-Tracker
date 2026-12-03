package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ParsedPeriod
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.model.TopicEntry
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.WeekGridBorderDark
import com.example.ui.theme.WeekGridBorderLight
import java.time.LocalDate

private enum class NotesFilter(val label: String) {
    ALL("All classes"),
    LOGGED("With notes"),
    TODAY("Today's classes")
}

private data class ClassNotesGroup(
    val classKey: String,
    val parsed: ParsedPeriod,
    val topics: List<TopicEntry>,
    val weekdayLabels: List<String>,
    val isScheduledToday: Boolean
)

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

private val SHORT_WEEKDAYS = mapOf(
    "1" to "Mon",
    "2" to "Tue",
    "3" to "Wed",
    "4" to "Thu",
    "5" to "Fri",
    "6" to "Sat"
)

@Composable
fun NotesScreen(
    appData: AppData,
    today: LocalDate,
    onAddTopic: (classKey: String, topicText: String) -> Unit,
    onUpdateTopic: (classKey: String, index: Int, newText: String) -> Unit,
    onDeleteTopic: (classKey: String, index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(NotesFilter.ALL) }
    var dialogState by remember { mutableStateOf<TopicDialogState?>(null) }
    val expandedKeys = remember { mutableStateMapOf<String, Boolean>() }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cardBorderColor = if (isDark) WeekGridBorderDark else WeekGridBorderLight

    val todayWeekdayKey = ScheduleEngine.weekdayKey(today)

    // Collect all unique class keys from weekly timetable, day overrides, and saved topic history
    val allClassGroups = remember(appData.tt, appData.ov, appData.tp, today) {
        val weekdaysByKey = linkedMapOf<String, MutableSet<String>>()

        // 1. Weekly timetable
        listOf("1", "2", "3", "4", "5", "6").forEach { dayKey ->
            appData.tt[dayKey].orEmpty().forEach { raw ->
                val normalized = ScheduleEngine.classKey(raw)
                if (normalized.isNotEmpty()) {
                    weekdaysByKey.getOrPut(normalized) { linkedSetOf() }.add(dayKey)
                }
            }
        }

        // 2. Today's effective slots (including overrides)
        val todayClassKeys = mutableSetOf<String>()
        for (pIdx in 0 until 8) {
            val rawToday = ScheduleEngine.effectivePeriodText(appData, today, pIdx)
            val norm = ScheduleEngine.classKey(rawToday)
            if (norm.isNotEmpty()) {
                todayClassKeys.add(norm)
                weekdaysByKey.getOrPut(norm) { linkedSetOf() }
            }
        }

        // 3. Any saved topic keys (even if removed/renamed in timetable)
        appData.tp.keys.forEach { rawKey ->
            val norm = ScheduleEngine.classKey(rawKey)
            if (norm.isNotEmpty()) {
                weekdaysByKey.getOrPut(norm) { linkedSetOf() }
            }
        }

        weekdaysByKey.entries.map { (key, dayKeys) ->
            val parsed = ScheduleEngine.parsePeriodText(key)
            val topics = appData.tp[key].orEmpty()
            val labels = dayKeys.mapNotNull { SHORT_WEEKDAYS[it] }
            val scheduledToday = key in todayClassKeys || (todayWeekdayKey != null && todayWeekdayKey in dayKeys)
            ClassNotesGroup(
                classKey = key,
                parsed = parsed,
                topics = topics,
                weekdayLabels = labels,
                isScheduledToday = scheduledToday
            )
        }.sortedWith(
            compareByDescending<ClassNotesGroup> { it.topics.isNotEmpty() }
                .thenByDescending { it.isScheduledToday }
                .thenBy { naturalClassSortKey(it.parsed.className ?: it.classKey) }
                .thenBy { it.parsed.subject }
        )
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

    val filteredGroups = remember(allClassGroups, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        allClassGroups.filter { group ->
            val passesFilter = when (activeFilter) {
                NotesFilter.ALL -> true
                NotesFilter.LOGGED -> group.topics.isNotEmpty()
                NotesFilter.TODAY -> group.isScheduledToday
            }
            if (!passesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            group.classKey.lowercase().contains(q) ||
                group.parsed.subject.lowercase().contains(q) ||
                (group.parsed.className?.lowercase()?.contains(q) == true) ||
                group.topics.any { it.t.lowercase().contains(q) || it.d.lowercase().contains(q) }
        }
    }

    val loggedCount = remember(allClassGroups) { allClassGroups.count { it.topics.isNotEmpty() } }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .testTag("notes_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Summary Card
            item(key = "notes_header") {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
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
                                Text(
                                    text = "$loggedCount of ${allClassGroups.size} classes have previous topics logged",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.80f)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = { dialogState = TopicDialogState.AddTopic(preselectedClassKey = null) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BusYellow,
                                    contentColor = BusYellowDarkInk
                                ),
                                modifier = Modifier.testTag("notes_add_top_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Add note",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Search & Filter Controls
            item(key = "notes_search_and_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("Search class, subject, or taught topic…") },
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
                        items(NotesFilter.entries) { filter ->
                            val selected = activeFilter == filter
                            FilterChip(
                                selected = selected,
                                onClick = { activeFilter = filter },
                                label = {
                                    val count = when (filter) {
                                        NotesFilter.ALL -> allClassGroups.size
                                        NotesFilter.LOGGED -> loggedCount
                                        NotesFilter.TODAY -> allClassGroups.count { it.isScheduledToday }
                                    }
                                    Text("${filter.label} ($count)")
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BusYellow,
                                    selectedLabelColor = BusYellowDarkInk
                                ),
                                modifier = Modifier.testTag("notes_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Today's one-day period notes (when present)
            if (todayPeriodNotes.isNotEmpty() && searchQuery.isBlank()) {
                item(key = "today_period_reminders") {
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
                                    text = "Today's period reminders",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            todayPeriodNotes.forEach { item ->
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
            }

            // Empty search / filter state
            if (filteredGroups.isEmpty()) {
                item(key = "notes_empty") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, cardBorderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "No matching class or topic found"
                                    activeFilter == NotesFilter.LOGGED -> "No class topics logged yet"
                                    else -> "No classes found for this filter"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Tap \"Add note\" above to record what you taught in any class.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                // Class-wise cards
                items(
                    items = filteredGroups,
                    key = { it.classKey }
                ) { group ->
                    val isExpanded = expandedKeys[group.classKey] == true
                    ClassNotesCard(
                        group = group,
                        isExpanded = isExpanded,
                        borderColor = cardBorderColor,
                        onToggleExpand = {
                            expandedKeys[group.classKey] = !isExpanded
                        },
                        onLogNewTopic = {
                            dialogState = TopicDialogState.AddTopic(preselectedClassKey = group.classKey)
                        },
                        onEditTopic = { idx, entry ->
                            dialogState = TopicDialogState.EditTopic(
                                classKey = group.classKey,
                                index = idx,
                                currentText = entry.t,
                                dateLabel = entry.d
                            )
                        },
                        onDeleteTopic = { idx ->
                            onDeleteTopic(group.classKey, idx)
                        }
                    )
                }
            }

            item(key = "notes_bottom_spacer") {
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Add / Edit Topic Dialog
    when (val dlg = dialogState) {
        is TopicDialogState.AddTopic -> {
            AddClassTopicDialog(
                availableClasses = allClassGroups.map { it.classKey },
                preselectedClassKey = dlg.preselectedClassKey,
                onDismiss = { dialogState = null },
                onSave = { selectedKey, text ->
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
                onDismiss = { dialogState = null },
                onSave = { updatedText ->
                    onUpdateTopic(dlg.classKey, dlg.index, updatedText)
                    dialogState = null
                }
            )
        }
        null -> Unit
    }
}

@Composable
private fun ClassNotesCard(
    group: ClassNotesGroup,
    isExpanded: Boolean,
    borderColor: Color,
    onToggleExpand: () -> Unit,
    onLogNewTopic: () -> Unit,
    onEditTopic: (index: Int, entry: TopicEntry) -> Unit,
    onDeleteTopic: (index: Int) -> Unit
) {
    val latest = group.topics.firstOrNull()
    val olderTopics = if (group.topics.size > 1) group.topics.drop(1) else emptyList()

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (group.isScheduledToday && latest != null) 1.5.dp else 1.dp,
            color = if (group.isScheduledToday && latest != null) BusYellow.copy(alpha = 0.75f) else borderColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_class_card_${group.classKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Card Header Row: Class chip, Subject, Today tag, and + Log action
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        group.parsed.className?.let { cls ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BusYellow
                            ) {
                                Text(
                                    text = "Class $cls",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = BusYellowDarkInk,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = group.parsed.subject,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (group.isScheduledToday) {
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

                    if (group.weekdayLabels.isNotEmpty()) {
                        Text(
                            text = group.weekdayLabels.joinToString("  •  "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .clickable(onClick = onLogNewTopic)
                        .testTag("notes_log_btn_${group.classKey}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Log topic for ${group.classKey}",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Log",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Latest Taught Topic Spotlight
            if (latest != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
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

                // Expandable previous history
                if (olderTopics.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleExpand)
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
                                text = if (isExpanded) {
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
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (isExpanded) "Collapse history" else "Expand history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(visible = isExpanded) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            HorizontalDivider(color = borderColor.copy(alpha = 0.6f))
                            olderTopics.forEachIndexed { offset, entry ->
                                val actualIndex = offset + 1
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = entry.d,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = entry.t,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onEditTopic(actualIndex, entry) }) {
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
            } else {
                Text(
                    text = "No topic logged yet — tap Log to save what you taught this class.",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AddClassTopicDialog(
    availableClasses: List<String>,
    preselectedClassKey: String?,
    onDismiss: () -> Unit,
    onSave: (classKey: String, topicText: String) -> Unit
) {
    var selectedClass by remember {
        mutableStateOf(preselectedClassKey ?: availableClasses.firstOrNull().orEmpty())
    }
    var topicText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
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
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedClass, topicText) },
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
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditClassTopicDialog(
    classKey: String,
    dateLabel: String,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var topicText by remember { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit note  •  $classKey ($dateLabel)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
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
        },
        confirmButton = {
            Button(
                onClick = { onSave(topicText) },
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
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Pads leading numbers (e.g., "1A" -> "01A", "10B" -> "10B") so class lists sort naturally.
 */
private fun naturalClassSortKey(input: String): String {
    return input.replace(Regex("\\d+")) { match ->
        match.value.padStart(3, '0')
    }
}
