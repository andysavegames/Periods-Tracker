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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.domain.IndianSchoolSubjectCatalog
import com.example.domain.ScheduleEngine
import com.example.domain.TimetableGridParseResult
import com.example.model.DefaultSeedData
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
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

private val PREVIEW_DAYS = listOf(
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat"
)

@Composable
fun PasteTimetableTextDialog(
    onDismiss: () -> Unit,
    onParse: (String) -> Unit
) {
    var pastedText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Paste weekly timetable text",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste Mon–Sat rows separated by commas, tabs, or pipes (use \"-\" for free periods; any LUNCH column is skipped automatically).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pastedText,
                    onValueChange = { pastedText = it },
                    label = { Text("Weekly timetable text") },
                    placeholder = {
                        Text(
                            "Mon: -, COMPUTER 5A, ART 2B, COMPUTER 3A, -, COMPUTER 4A, ART 1B, LIBRARY 5A\n" +
                                "Tue: COMPUTER 3B, COMPUTER 4B, LIBRARY 5B, COMPUTER 5B, -, ART 2B, -, VE 6A"
                        )
                    },
                    minLines = 6,
                    maxLines = 9,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_timetable_text_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onParse(pastedText) },
                enabled = pastedText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BusYellow,
                    contentColor = BusYellowDarkInk
                ),
                modifier = Modifier.testTag("paste_timetable_parse_button")
            ) {
                Text("Review grid", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Full-width editable 6x8 review modal shown after scanning a printed timetable photo offline
 * or pasting timetable text. Teachers can tap any cell to fix handwritten corrections before
 * replacing their weekly schedule.
 */
@Composable
fun ParsedTimetableReviewDialog(
    result: TimetableGridParseResult,
    onDismiss: () -> Unit,
    onApply: (grid: Map<String, List<String>>, updatedTeacherName: String?) -> Unit,
    hasActivePhoto: Boolean = false,
    isRescanning: Boolean = false,
    inlineErrorMessage: String? = null,
    onDismissInlineError: (() -> Unit)? = null,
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

    var editingCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var applyDetectedTitle by remember(result) { mutableStateOf(false) }
    var shiftStartCol by remember(result) { mutableIntStateOf(0) }
    var showRawOcr by remember(result) { mutableStateOf(false) }

    fun shiftGridColumns(direction: Int, startCol: Int, onlyDay: Int? = null) {
        val daysToUpdate = if (onlyDay != null) listOf(onlyDay) else (1..6).toList()
        for (dayNum in daysToUpdate) {
            val row = editableGrid[dayNum].orEmpty().toMutableList().apply {
                while (size < 8) add("")
            }
            val updated = row.toMutableList()
            if (direction < 0) {
                for (c in startCol until 7) {
                    updated[c] = row[c + 1]
                }
                updated[7] = ""
            } else {
                for (c in 7 downTo (startCol + 1)) {
                    updated[c] = row[c - 1]
                }
                updated[startCol] = ""
            }
            editableGrid[dayNum] = updated
        }
    }

    val totalClasses = (1..6).sumOf { dayNum ->
        editableGrid[dayNum].orEmpty().count { it.isNotBlank() }
    }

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
                .heightIn(max = 680.dp)
                .testTag("parsed_timetable_review_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                // Navy Header Bar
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
                            text = "Review weekly timetable",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = buildString {
                                append("$totalClasses classes  •  ${result.scanEngineLabel}")
                                if (result.appliedRotationDegrees != 0) {
                                    append(" (${result.appliedRotationDegrees}°)")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = BusYellow
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close preview",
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

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(vScroll)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (hasActivePhoto) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Not accurate? Rotate, crop tightly, or try optional AI Vision:",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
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
                                                .testTag("timetable_review_rotate_rescan_button")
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
                                                .testTag("timetable_review_crop_button")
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
                                                .testTag("timetable_review_ai_vision_button")
                                        ) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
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
                                .testTag("timetable_review_inline_error_banner")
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

                    // Quick Column Shift helper for instant fix if a break column drifted on a blurry photo
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Quick column shift",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                TextButton(
                                    onClick = {
                                        for (dayNum in 1..6) {
                                            val src = result.grid[dayNum.toString()].orEmpty()
                                            editableGrid[dayNum] = List(8) { idx -> src.getOrNull(idx)?.trim().orEmpty() }
                                        }
                                    },
                                    modifier = Modifier.testTag("preview_shift_reset_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(0 to "All (I–VIII)", 2 to "From III", 4 to "From V").forEach { (colIdx, label) ->
                                    FilterChip(
                                        selected = shiftStartCol == colIdx,
                                        onClick = { shiftStartCol = colIdx },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("preview_shift_scope_$colIdx")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { shiftGridColumns(direction = -1, startCol = shiftStartCol) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("preview_shift_left_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text("Shift left", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { shiftGridColumns(direction = 1, startCol = shiftStartCol) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("preview_shift_right_button")
                                ) {
                                    Text("Shift right", style = MaterialTheme.typography.labelMedium)
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Editable 6x8 High-Contrast Table with sticky Day column
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = freeCellBg,
                        border = BorderStroke(1.5.dp, outerBorderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                        ) {
                            // Left sticky Day column
                            Column(modifier = Modifier.width(54.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .background(NavyHeroTop),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "DAY",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellow
                                    )
                                }
                                HorizontalDivider(thickness = 1.5.dp, color = outerBorderColor)
                                PREVIEW_DAYS.forEachIndexed { idx, (_, label) ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(64.dp)
                                            .background(dayColBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (idx < PREVIEW_DAYS.lastIndex) {
                                        HorizontalDivider(thickness = 1.dp, color = gridLineColor)
                                    }
                                }
                            }

                            VerticalDivider(thickness = 1.5.dp, color = outerBorderColor)

                            // Right horizontally scrollable Periods I..VIII
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(hScroll)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .height(40.dp)
                                            .background(NavyHero)
                                    ) {
                                        DefaultSeedData.ROMAN_PERIODS.forEachIndexed { pIdx, roman ->
                                            Box(
                                                modifier = Modifier
                                                    .width(98.dp)
                                                    .fillMaxHeight(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "Per $roman",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BusYellow
                                                )
                                            }
                                            if (pIdx < 7) {
                                                VerticalDivider(
                                                    thickness = 1.dp,
                                                    color = Color.White.copy(alpha = 0.22f)
                                                )
                                            }
                                        }
                                    }

                                    HorizontalDivider(thickness = 1.5.dp, color = outerBorderColor)

                                    PREVIEW_DAYS.forEachIndexed { dayIdx, (dayNum, _) ->
                                        val row = editableGrid[dayNum].orEmpty()
                                        Row(modifier = Modifier.height(64.dp)) {
                                            for (pIdx in 0 until 8) {
                                                val raw = row.getOrNull(pIdx).orEmpty()
                                                val parsed = ScheduleEngine.parsePeriodText(raw)
                                                val isFree = parsed.isFree

                                                Box(
                                                    modifier = Modifier
                                                        .width(98.dp)
                                                        .fillMaxHeight()
                                                        .background(if (isFree) freeCellBg else classCellBg)
                                                        .clickable { editingCell = dayNum to pIdx }
                                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                                        .testTag("preview_cell_${dayNum}_$pIdx")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Edit,
                                                        contentDescription = "Edit cell",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(11.dp)
                                                    )
                                                    Column(
                                                        modifier = Modifier.fillMaxSize(),
                                                        verticalArrangement = Arrangement.Center,
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        if (isFree) {
                                                            Text(
                                                                text = "Free",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontStyle = FontStyle.Italic,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                            )
                                                        } else {
                                                            Text(
                                                                text = parsed.subject,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                                textAlign = TextAlign.Center
                                                            )
                                                            parsed.className?.let { cls ->
                                                                Spacer(modifier = Modifier.height(3.dp))
                                                                Surface(
                                                                    shape = RoundedCornerShape(5.dp),
                                                                    color = BusYellow
                                                                ) {
                                                                    Text(
                                                                        text = cls,
                                                                        fontSize = 10.sp,
                                                                        fontWeight = FontWeight.ExtraBold,
                                                                        color = BusYellowDarkInk,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }

                                                if (pIdx < 7) {
                                                    VerticalDivider(thickness = 1.dp, color = gridLineColor)
                                                }
                                            }
                                        }

                                        if (dayIdx < PREVIEW_DAYS.lastIndex) {
                                            HorizontalDivider(thickness = 1.dp, color = gridLineColor)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Optional detected header title toggle
                    if (!result.detectedHeaderTitle.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { applyDetectedTitle = !applyDetectedTitle }
                        ) {
                            Checkbox(
                                checked = applyDetectedTitle,
                                onCheckedChange = { applyDetectedTitle = it }
                            )
                            Text(
                                text = "Also set header title to \"${result.detectedHeaderTitle}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Expandable Raw OCR Text viewer for diagnosing blurry photos
                    if (result.rawOcrLines.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showRawOcr = !showRawOcr }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("preview_timetable_raw_ocr_toggle"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "View detected OCR text (${result.rawOcrLines.size} lines)",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = if (showRawOcr) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (showRawOcr) "Hide detected OCR text" else "Show detected OCR text",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            .padding(12.dp)
                                            .testTag("preview_timetable_raw_ocr_text")
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Replaces Mon–Sat weekly period slots only. Your class notes, bell timings, and holidays stay untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                // Action footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val finalMap = (1..6).associate { dayNum ->
                                dayNum.toString() to editableGrid[dayNum].orEmpty()
                            }
                            val newTitle = if (applyDetectedTitle) result.detectedHeaderTitle else null
                            onApply(finalMap, newTitle)
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("parsed_timetable_apply_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Apply timetable", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Inline quick cell-edit dialog for fixing handwritten pen corrections (e.g. LIBRARY 3A -> LIBRARY 3B)
    editingCell?.let { (dayNum, pIdx) ->
        val dayName = PREVIEW_DAYS.firstOrNull { it.first == dayNum }?.second ?: "Day $dayNum"
        val roman = DefaultSeedData.ROMAN_PERIODS.getOrElse(pIdx) { "${pIdx + 1}" }
        val currentVal = editableGrid[dayNum]?.getOrNull(pIdx).orEmpty()
        val initialSplit = remember(dayNum, pIdx, currentVal) {
            IndianSchoolSubjectCatalog.splitSubjectAndClass(currentVal)
        }
        var subjectDraft by remember(dayNum, pIdx, currentVal) { mutableStateOf(initialSplit.first) }
        var classDraft by remember(dayNum, pIdx, currentVal) { mutableStateOf(initialSplit.second) }

        AlertDialog(
            onDismissRequest = { editingCell = null },
            title = {
                Text(
                    text = "$dayName  •  Period $roman",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SubjectAndClassFields(
                        subjectValue = subjectDraft,
                        onSubjectChange = { subjectDraft = it },
                        classValue = classDraft,
                        onClassChange = { classDraft = it },
                        subjectTestTag = "preview_cell_edit_subject_input",
                        classTestTag = "preview_cell_edit_class_input",
                        chipTagPrefix = "preview_subject_chip"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                shiftGridColumns(direction = -1, startCol = pIdx, onlyDay = dayNum)
                                editingCell = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Row ← from $roman", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = {
                                shiftGridColumns(direction = 1, startCol = pIdx, onlyDay = dayNum)
                                editingCell = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Row → from $roman", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val combined = IndianSchoolSubjectCatalog.combineSubjectAndClass(subjectDraft, classDraft)
                        val updatedRow = editableGrid[dayNum].orEmpty().toMutableList().apply {
                            while (size < 8) add("")
                            this[pIdx] = combined
                        }
                        editableGrid[dayNum] = updatedRow
                        editingCell = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier.testTag("preview_cell_edit_save_button")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (currentVal.isNotBlank()) {
                        TextButton(
                            onClick = {
                                val updatedRow = editableGrid[dayNum].orEmpty().toMutableList().apply {
                                    while (size < 8) add("")
                                    this[pIdx] = ""
                                }
                                editableGrid[dayNum] = updatedRow
                                editingCell = null
                            }
                        ) {
                            Text("Mark Free")
                        }
                    }
                    TextButton(onClick = { editingCell = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}
