package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DiscoveredSyllabusTrack
import com.example.domain.SyllabusSyncEngine
import com.example.domain.SyllabusTrackComparison
import com.example.model.AppData
import com.example.ui.theme.AlertRed
import com.example.ui.theme.AlertRedDark
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.EditedBadgeBgDark
import com.example.ui.theme.EditedBadgeBgLight
import com.example.ui.theme.EditedBadgeTextDark
import com.example.ui.theme.EditedBadgeTextLight
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.TealRelaxedTop
import com.example.ui.theme.WeekGridBorderDark
import com.example.ui.theme.WeekGridBorderLight

@Composable
fun SyllabusSyncView(
    appData: AppData,
    onSaveTrack: (grade: String, subject: String, sections: List<String>) -> Unit,
    onDeleteTrack: (trackKey: String) -> Unit,
    onAddChapters: (trackKey: String, rawTitles: List<String>) -> Unit,
    onToggleChapterSection: (trackKey: String, chapterId: String, section: String) -> Unit,
    onDeleteChapter: (trackKey: String, chapterId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val discoveredTracks = remember(appData.tt, appData.ov) {
        SyllabusSyncEngine.discoverTimetableTracks(appData)
    }
    val comparisons = remember(appData.syllabus) {
        appData.syllabus.map { SyllabusSyncEngine.analyzeTrack(it) }
    }
    val existingKeys = remember(appData.syllabus) {
        appData.syllabus.mapTo(mutableSetOf()) { it.trackKey.uppercase() }
    }
    val unaddedDiscovered = remember(discoveredTracks, existingKeys) {
        discoveredTracks.filter { it.trackKey.uppercase() !in existingKeys }
    }

    var selectedGradeFilter by remember { mutableStateOf<String?>(null) }
    var showOutOfSyncOnly by remember { mutableStateOf(false) }
    var showAddTrackDialog by remember { mutableStateOf(false) }
    var addChaptersTarget by remember { mutableStateOf<SyllabusTrackComparison?>(null) }
    var deleteTrackTarget by remember { mutableStateOf<SyllabusTrackComparison?>(null) }
    val expandedTracks = remember { mutableStateMapOf<String, Boolean>() }

    val availableGrades = remember(comparisons) {
        comparisons.map { it.track.grade }.distinct()
    }
    val filteredComparisons = remember(comparisons, selectedGradeFilter, showOutOfSyncOnly) {
        comparisons.filter { comp ->
            val matchesGrade = selectedGradeFilter == null || comp.track.grade == selectedGradeFilter
            val matchesSync = !showOutOfSyncOnly || !comp.isInSync
            matchesGrade && matchesSync
        }
    }

    val inSyncCount = comparisons.count { it.isInSync && it.track.chapters.isNotEmpty() }
    val outOfSyncCount = comparisons.count { !it.isInSync }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val borderColor = if (isDark) WeekGridBorderDark else WeekGridBorderLight

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .testTag("syllabus_sync_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Summary Hero Banner
        item(key = "syllabus_hero") {
            Card(
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(NavyHeroTop, NavyHeroBottom)))
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Syllabus & Section Sync",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Compare chapters completed across parallel sections",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { showAddTrackDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BusYellow,
                                    contentColor = BusYellowDarkInk
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("syllabus_add_track_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add syllabus subject",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add", fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SyllabusStatChip(
                                label = "${comparisons.size} Tracks",
                                tint = Color.White.copy(alpha = 0.16f),
                                textColor = Color.White
                            )
                            SyllabusStatChip(
                                label = "$inSyncCount In Sync",
                                tint = TealRelaxedTop.copy(alpha = 0.65f),
                                textColor = MintCountdown
                            )
                            if (outOfSyncCount > 0) {
                                SyllabusStatChip(
                                    label = "$outOfSyncCount Catch-Up",
                                    tint = BusYellow.copy(alpha = 0.22f),
                                    textColor = BusYellow
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick-add strip from discovered parallel timetable subjects
        if (unaddedDiscovered.isNotEmpty()) {
            item(key = "syllabus_discovered") {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Quick-add from your timetable",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap any subject to track chapter progress across its sections.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(unaddedDiscovered, key = { it.trackKey }) { item ->
                                OutlinedButton(
                                    onClick = {
                                        onSaveTrack(item.grade, item.subject, item.sections)
                                        expandedTracks[item.trackKey] = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("syllabus_quick_add_${item.trackKey}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Class ${item.grade} ${item.subject} (${item.sections.joinToString(", ")})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Filter row (when tracks exist)
        if (comparisons.isNotEmpty()) {
            item(key = "syllabus_filters") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        FilterChip(
                            selected = showOutOfSyncOnly,
                            onClick = { showOutOfSyncOnly = !showOutOfSyncOnly },
                            label = {
                                Text(
                                    if (outOfSyncCount > 0) "Need catch-up ($outOfSyncCount)" else "Need catch-up"
                                )
                            },
                            modifier = Modifier.testTag("syllabus_filter_out_of_sync")
                        )
                    }
                    if (availableGrades.size > 1) {
                        item {
                            FilterChip(
                                selected = selectedGradeFilter == null,
                                onClick = { selectedGradeFilter = null },
                                label = { Text("All classes") }
                            )
                        }
                        items(availableGrades) { grade ->
                            FilterChip(
                                selected = selectedGradeFilter == grade,
                                onClick = {
                                    selectedGradeFilter = if (selectedGradeFilter == grade) null else grade
                                },
                                label = { Text("Class $grade") }
                            )
                        }
                    }
                }
            }
        }

        // Empty state
        if (filteredComparisons.isEmpty()) {
            item(key = "syllabus_empty") {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, borderColor),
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
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (isDark) MintCountdown else TealRelaxedTop,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (comparisons.isEmpty()) {
                                "No syllabus tracks yet"
                            } else {
                                "All matching tracks are in sync"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (comparisons.isEmpty()) {
                                "Pick a subject above or tap Add to compare chapters across sections like 5A and 5B."
                            } else {
                                "Switch off the filter to view every tracked subject."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredComparisons, key = { it.track.trackKey }) { comp ->
                val isExpanded = expandedTracks[comp.track.trackKey] ?: (!comp.isInSync || filteredComparisons.size == 1)
                SyllabusTrackCard(
                    comparison = comp,
                    expanded = isExpanded,
                    isDark = isDark,
                    borderColor = borderColor,
                    onToggleExpand = {
                        expandedTracks[comp.track.trackKey] = !isExpanded
                    },
                    onAddChaptersClick = { addChaptersTarget = comp },
                    onDeleteTrackClick = { deleteTrackTarget = comp },
                    onToggleChapterSection = { chapterId, section ->
                        onToggleChapterSection(comp.track.trackKey, chapterId, section)
                    },
                    onDeleteChapter = { chapterId ->
                        onDeleteChapter(comp.track.trackKey, chapterId)
                    }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showAddTrackDialog) {
        AddSyllabusTrackDialog(
            discoveredTracks = unaddedDiscovered,
            onDismiss = { showAddTrackDialog = false },
            onSave = { grade, subject, sections ->
                val key = SyllabusSyncEngine.buildTrackKey(grade, subject)
                onSaveTrack(grade, subject, sections)
                expandedTracks[key] = true
                showAddTrackDialog = false
            }
        )
    }

    addChaptersTarget?.let { target ->
        AddSyllabusChaptersDialog(
            trackLabel = "Class ${target.track.grade} • ${target.track.subject}",
            onDismiss = { addChaptersTarget = null },
            onConfirm = { titles ->
                onAddChapters(target.track.trackKey, titles)
                expandedTracks[target.track.trackKey] = true
                addChaptersTarget = null
            }
        )
    }

    deleteTrackTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTrackTarget = null },
            title = { Text("Delete syllabus track?") },
            text = {
                Text(
                    "Remove Class ${target.track.grade} ${target.track.subject} and its ${target.track.chapters.size} chapter(s)? Your regular Class Notes will not be affected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTrack(target.track.trackKey)
                        deleteTrackTarget = null
                    }
                ) {
                    Text("Delete", color = if (isDark) AlertRedDark else AlertRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTrackTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyllabusTrackCard(
    comparison: SyllabusTrackComparison,
    expanded: Boolean,
    isDark: Boolean,
    borderColor: Color,
    onToggleExpand: () -> Unit,
    onAddChaptersClick: () -> Unit,
    onDeleteTrackClick: () -> Unit,
    onToggleChapterSection: (chapterId: String, section: String) -> Unit,
    onDeleteChapter: (chapterId: String) -> Unit
) {
    val track = comparison.track
    val syncAccent = if (comparison.isInSync) {
        if (isDark) MintCountdown else TealRelaxedTop
    } else {
        if (isDark) EditedBadgeTextDark else EditedBadgeTextLight
    }
    val syncBadgeBg = if (comparison.isInSync) {
        syncAccent.copy(alpha = 0.14f)
    } else {
        if (isDark) EditedBadgeBgDark else EditedBadgeBgLight
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (!comparison.isInSync) 1.5.dp else 1.dp,
            color = if (!comparison.isInSync) BusYellow.copy(alpha = 0.75f) else borderColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("syllabus_track_card_${track.trackKey}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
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
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = BusYellow
                        ) {
                            Text(
                                text = "Class ${track.grade}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = BusYellowDarkInk,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = track.subject,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Sync status pill
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = syncBadgeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (comparison.isInSync) Icons.Default.CheckCircle else Icons.Default.SyncProblem,
                                contentDescription = null,
                                tint = syncAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = comparison.syncBadgeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = syncAccent
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("syllabus_expand_${track.trackKey}")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse chapters" else "Expand chapters"
                    )
                }
            }

            // Per-section progress bars
            if (comparison.sectionProgress.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    comparison.sectionProgress.forEach { prog ->
                        val isLagging = !comparison.isInSync && comparison.behindSection == prog.section
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = prog.section,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isLagging) syncAccent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.width(42.dp)
                            )
                            LinearProgressIndicator(
                                progress = { prog.fraction },
                                color = if (isLagging) BusYellow else (if (isDark) MintCountdown else TealRelaxedTop),
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = "${prog.completedCount}/${prog.totalCount}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(38.dp)
                            )
                        }
                    }
                }
            }

            // Catch-up hint
            comparison.catchUpSummary?.let { hint ->
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isDark) EditedBadgeBgDark else EditedBadgeBgLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) EditedBadgeTextDark else EditedBadgeTextLight,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Expanded chapter × section matrix
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

                    if (track.chapters.isEmpty()) {
                        Text(
                            text = "No chapters added yet. Tap Add chapters below to list your syllabus units.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        track.chapters.forEachIndexed { idx, chapter ->
                            val allDone = track.sections.isNotEmpty() && track.sections.all { sec ->
                                chapter.completedSections.any { it.equals(sec, ignoreCase = true) }
                            }
                            val someDone = chapter.completedSections.isNotEmpty() && !allDone

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                    alpha = if (someDone) 0.55f else 0.35f
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${idx + 1}. ${chapter.title}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { onDeleteChapter(chapter.id) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Delete chapter ${chapter.title}",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        track.sections.forEach { sec ->
                                            val done = chapter.completedSections.any { it.equals(sec, ignoreCase = true) }
                                            FilterChip(
                                                selected = done,
                                                onClick = { onToggleChapterSection(chapter.id, sec) },
                                                label = {
                                                    Text(
                                                        text = if (done) "$sec Done" else sec,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                },
                                                leadingIcon = if (done) {
                                                    {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                } else {
                                                    null
                                                },
                                                modifier = Modifier.testTag("syllabus_toggle_${track.trackKey}_${chapter.id}_$sec")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Card footer actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onAddChaptersClick,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("syllabus_add_chapters_${track.trackKey}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add chapters")
                        }
                        TextButton(
                            onClick = onDeleteTrackClick,
                            modifier = Modifier.testTag("syllabus_delete_track_${track.trackKey}")
                        ) {
                            Text(
                                text = "Remove track",
                                color = if (isDark) AlertRedDark else AlertRed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyllabusStatChip(
    label: String,
    tint: Color,
    textColor: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AddSyllabusTrackDialog(
    discoveredTracks: List<DiscoveredSyllabusTrack>,
    onDismiss: () -> Unit,
    onSave: (grade: String, subject: String, sections: List<String>) -> Unit
) {
    var grade by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var sectionsText by remember { mutableStateOf("") }

    val parsedSections = sectionsText
        .split(",", " ", "\n")
        .map { it.trim().uppercase() }
        .filter { it.isNotEmpty() }
        .distinct()

    val canSave = grade.isNotBlank() && subject.isNotBlank() && parsedSections.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add syllabus track") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (discoveredTracks.isNotEmpty()) {
                    Text(
                        text = "Pick from timetable:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(discoveredTracks.take(8), key = { it.trackKey }) { item ->
                            FilterChip(
                                selected = grade == item.grade && subject.equals(item.subject, ignoreCase = true),
                                onClick = {
                                    grade = item.grade
                                    subject = item.subject
                                    sectionsText = item.sections.joinToString(", ")
                                },
                                label = { Text("${item.grade} ${item.subject}") }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = grade,
                    onValueChange = { grade = it },
                    label = { Text("Class / Grade (e.g. 5)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject (e.g. COMPUTER)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = sectionsText,
                    onValueChange = { sectionsText = it },
                    label = { Text("Sections (e.g. 5A, 5B)") },
                    supportingText = { Text("Separate parallel sections with commas or spaces") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(grade, subject, parsedSections) },
                enabled = canSave
            ) {
                Text("Save track")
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
private fun AddSyllabusChaptersDialog(
    trackLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    val titles = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add chapters") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = trackLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("One chapter per line") },
                    placeholder = { Text("Ch 1: Parts of Computer\nCh 2: Keyboard & Mouse\nCh 3: Paint Tools") },
                    minLines = 3,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth()
                )
                if (titles.isNotEmpty()) {
                    Text(
                        text = "${titles.size} chapter(s) ready to add",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(titles) },
                enabled = titles.isNotEmpty()
            ) {
                Text("Add (${titles.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
