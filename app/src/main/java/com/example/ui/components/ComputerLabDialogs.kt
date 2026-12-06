package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.ComputerLabComparator
import com.example.domain.LabFreeRule
import com.example.domain.TimetableGridParseResult
import com.example.domain.WeeklyLabComparisonSummary
import com.example.model.DefaultSeedData
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHero
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.WeekCellClassDark
import com.example.ui.theme.WeekCellClassLight
import com.example.ui.theme.WeekCellFreeDark
import com.example.ui.theme.WeekCellFreeLight
import com.example.ui.theme.WeekDayColBgDark
import com.example.ui.theme.WeekDayColBgLight
import com.example.ui.theme.WeekGridBorderDark
import com.example.ui.theme.WeekGridBorderLight
import com.example.ui.theme.WeekGridOuterBorderDark
import com.example.ui.theme.WeekGridOuterBorderLight

private val LAB_DAYS = listOf(
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat"
)

/**
 * Interactive Review & Compare dialog shown every time another teacher's timetable photo is
 * uploaded (or pasted / edited). Allows selecting the Lab-Free Rule before comparing, editing any
 * cell, and previewing the exact Class 3–5 free vs. busy lab counts before saving.
 */
@Composable
fun ComputerLabReviewCompareDialog(
    result: TimetableGridParseResult,
    myTimetable: Map<String, List<String>>,
    initialTeacherName: String,
    initialRule: LabFreeRule,
    onDismiss: () -> Unit,
    onApply: (grid: Map<String, List<String>>, teacherName: String, rule: LabFreeRule) -> Unit,
    hasActivePhoto: Boolean = false,
    isRescanning: Boolean = false,
    onRotateAndRescan: (() -> Unit)? = null,
    onOpenCropRotate: (() -> Unit)? = null,
    onScanWithAiVision: (() -> Unit)? = null
) {
    val editableGrid = remember(result) {
        mutableStateMapOf<Int, List<String>>().apply {
            for (dayNum in 1..6) {
                val src = result.grid[dayNum.toString()].orEmpty()
                put(dayNum, List(8) { idx -> src.getOrNull(idx)?.trim().orEmpty() })
            }
        }
    }

    var teacherName by remember(result, initialTeacherName) {
        mutableStateOf(
            result.detectedHeaderTitle?.takeIf { it.isNotBlank() }
                ?: initialTeacherName
        )
    }
    var selectedRule by remember(result, initialRule) { mutableStateOf(initialRule) }
    var editingCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val snapshotMap: Map<String, List<String>> = (1..6).associate { dayNum ->
        dayNum.toString() to editableGrid[dayNum].orEmpty()
    }
    val liveComparison = ComputerLabComparator.computeWeeklyComparison(
        myTimetable = myTimetable,
        otherTimetable = snapshotMap,
        rule = selectedRule
    )

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val gridLineColor = if (isDark) WeekGridBorderDark else WeekGridBorderLight
    val outerBorderColor = if (isDark) WeekGridOuterBorderDark else WeekGridOuterBorderLight
    val classCellBg = if (isDark) WeekCellClassDark else WeekCellClassLight
    val freeCellBg = if (isDark) WeekCellFreeDark else WeekCellFreeLight
    val dayColBg = if (isDark) WeekDayColBgDark else WeekDayColBgLight

    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 700.dp)
                .testTag("lab_review_compare_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyHero)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Compare teacher timetable",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Choose rule, verify cells & save comparison",
                            style = MaterialTheme.typography.bodySmall,
                            color = BusYellow
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close comparison dialog",
                            tint = Color.White
                        )
                    }
                }

                if (isRescanning) {
                    LinearProgressIndicator(
                        color = BusYellow,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(vScroll)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (hasActivePhoto) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (onRotateAndRescan != null) {
                                OutlinedButton(
                                    onClick = onRotateAndRescan,
                                    enabled = !isRescanning,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("lab_review_rotate_rescan_button")
                                ) {
                                    Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Rotate", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                            if (onOpenCropRotate != null) {
                                OutlinedButton(
                                    onClick = onOpenCropRotate,
                                    enabled = !isRescanning,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(0.85f)
                                        .heightIn(min = 48.dp)
                                        .testTag("lab_review_crop_button")
                                ) {
                                    Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Crop", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                            if (onScanWithAiVision != null) {
                                Button(
                                    onClick = onScanWithAiVision,
                                    enabled = !isRescanning,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BusYellow,
                                        contentColor = BusYellowDarkInk
                                    ),
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("lab_review_ai_vision_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("AI Vision", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }

                    if (result.warnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = result.warnings.joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    // Teacher name input
                    OutlinedTextField(
                        value = teacherName,
                        onValueChange = { teacherName = it },
                        label = { Text("Other teacher name (optional)") },
                        placeholder = { Text("e.g., Senior CS Teacher") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lab_review_teacher_name_input")
                    )

                    // Rule choice BEFORE comparison
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Select comparison rule",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LabFreeRuleSelector(
                            selectedRule = selectedRule,
                            onSelectRule = { selectedRule = it },
                            tagPrefix = "lab_review_rule"
                        )
                    }

                    // Live Comparison Summary Banner
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.2.dp, MintCountdown),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lab_review_live_summary")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Computer,
                                contentDescription = null,
                                tint = MintCountdown,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${liveComparison.freeLabPeriods} of ${liveComparison.totalClass3To5Periods} Class 3–5 periods have a free lab",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "${liveComparison.busyLabPeriods} busy periods  •  Tap any cell below to fix OCR text",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }

                    // Editable 6x8 Grid
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, outerBorderColor),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.horizontalScroll(hScroll)) {
                            // Header Row
                            Row(
                                modifier = Modifier
                                    .background(NavyHeroTop)
                                    .height(IntrinsicSize.Min)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(52.dp)
                                        .padding(vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "DAY",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                VerticalDivider(color = Color.White.copy(alpha = 0.25f))
                                for (pIdx in 0 until 8) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .width(84.dp)
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = DefaultSeedData.ROMAN_PERIODS[pIdx],
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BusYellow
                                        )
                                    }
                                    if (pIdx < 7) {
                                        VerticalDivider(color = Color.White.copy(alpha = 0.2f))
                                    }
                                }
                            }

                            // Mon..Sat rows
                            LAB_DAYS.forEach { (dayNum, dayLabel) ->
                                HorizontalDivider(color = gridLineColor)
                                val rowCells = editableGrid[dayNum].orEmpty()
                                val myRow = myTimetable[dayNum.toString()].orEmpty()
                                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .width(52.dp)
                                            .fillMaxHeight()
                                            .background(dayColBg)
                                            .padding(vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = dayLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    VerticalDivider(color = gridLineColor)

                                    for (pIdx in 0 until 8) {
                                        val otherText = rowCells.getOrNull(pIdx).orEmpty()
                                        val myText = myRow.getOrNull(pIdx).orEmpty()
                                        val isMyClass3To5 = ComputerLabComparator.isTargetGradeClass3To5(myText)
                                        val isLabFreeHere = isMyClass3To5 && ComputerLabComparator.isOtherSlotLabFree(otherText, selectedRule)
                                        val bg = when {
                                            isLabFreeHere -> MintCountdown.copy(alpha = 0.22f)
                                            otherText.isBlank() -> freeCellBg
                                            else -> classCellBg
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .width(84.dp)
                                                .fillMaxHeight()
                                                .background(bg)
                                                .clickable { editingCell = dayNum to pIdx }
                                                .padding(horizontal = 4.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = otherText.ifBlank { "Free" },
                                                fontSize = 11.sp,
                                                lineHeight = 13.sp,
                                                fontWeight = if (isLabFreeHere) FontWeight.Bold else FontWeight.Medium,
                                                fontStyle = if (otherText.isBlank()) FontStyle.Italic else FontStyle.Normal,
                                                color = if (otherText.isBlank()) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (pIdx < 7) {
                                            VerticalDivider(color = gridLineColor)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Footer Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.85f)
                            .height(48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onApply(snapshotMap, teacherName.trim(), selectedRule)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("lab_review_save_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save & Compare", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Inline cell editor dialog
    editingCell?.let { (dayNum, pIdx) ->
        val dayName = LAB_DAYS.firstOrNull { it.first == dayNum }?.second ?: "Day $dayNum"
        val roman = DefaultSeedData.ROMAN_PERIODS.getOrElse(pIdx) { "${pIdx + 1}" }
        var cellDraft by remember(dayNum, pIdx) {
            mutableStateOf(editableGrid[dayNum]?.getOrNull(pIdx).orEmpty())
        }
        AlertDialog(
            onDismissRequest = { editingCell = null },
            title = {
                Text(
                    text = "Edit $dayName • Period $roman",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = cellDraft,
                    onValueChange = { cellDraft = it },
                    label = { Text("Other teacher's subject & class") },
                    placeholder = { Text("Leave blank for free period") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val row = editableGrid[dayNum]?.toMutableList() ?: MutableList(8) { "" }
                        while (row.size < 8) row.add("")
                        row[pIdx] = cellDraft.trim()
                        editableGrid[dayNum] = row
                        editingCell = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    )
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            val row = editableGrid[dayNum]?.toMutableList() ?: MutableList(8) { "" }
                            while (row.size < 8) row.add("")
                            row[pIdx] = ""
                            editableGrid[dayNum] = row
                            editingCell = null
                        }
                    ) {
                        Text("Mark free")
                    }
                    TextButton(onClick = { editingCell = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

/**
 * Displays all Mon–Sat Class 3–5 periods from the user's timetable alongside the other teacher's
 * period and whether the Computer Lab is Free or Busy.
 */
@Composable
fun WeeklyLabMatchesDialog(
    teacherLabel: String,
    rule: LabFreeRule,
    summary: WeeklyLabComparisonSummary,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Weekly Computer Lab Schedule",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Vs. ${teacherLabel.ifBlank { "Other teacher" }}  •  ${rule.shortLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            if (summary.matches.isEmpty()) {
                Text(
                    text = "No Class 3–5 periods were found in your weekly timetable.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${summary.freeLabPeriods} free lab  •  ${summary.busyLabPeriods} busy across ${summary.totalClass3To5Periods} Class 3–5 periods",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val groupedByDay = summary.matches.groupBy { it.dayNum }
                    groupedByDay.forEach { (_, dayMatches) ->
                        val dayTitle = dayMatches.first().dayLabel
                        Text(
                            text = dayTitle.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        dayMatches.forEach { m ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (m.isLabFree) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (m.isLabFree) MintCountdown.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Per ${m.periodRoman}  •  ${m.myClassText}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (m.otherSlotText.isBlank()) {
                                                "Other teacher: Free"
                                            } else {
                                                "Other teacher: ${m.otherSlotText}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (m.isLabFree) MintCountdown else MaterialTheme.colorScheme.error
                                    ) {
                                        Text(
                                            text = if (m.isLabFree) "FREE" else "BUSY",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (m.isLabFree) NavyHero else MaterialTheme.colorScheme.onError,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}
