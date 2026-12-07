package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.model.SlotType
import com.example.ui.components.PasteTimetableTextDialog
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHero
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.TabularClockStyle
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
import java.time.DayOfWeek
import java.time.LocalDate

private val WEEK_DAYS = listOf(
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat"
)

private val DAY_COL_WIDTH = 66.dp
private val PERIOD_COL_WIDTH = 114.dp
private val HEADER_ROW_HEIGHT = 56.dp
private val DATA_ROW_HEIGHT = 76.dp

@Composable
fun WeekScreen(
    appData: AppData,
    today: LocalDate,
    isScanningTimetableImage: Boolean,
    onTapCell: (weekdayNumber: Int, periodIndex: Int) -> Unit,
    onScanTimetablePhoto: () -> Unit,
    onParseTimetableText: (String) -> Unit,
    onResetWeeklyTimetable: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    var showPasteDialog by remember { mutableStateOf(false) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    val todayWeekdayNumber = if (today.dayOfWeek == DayOfWeek.SUNDAY) -1 else today.dayOfWeek.value
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val gridLineColor = if (isDark) WeekGridBorderDark else WeekGridBorderLight
    val outerBorderColor = if (isDark) WeekGridOuterBorderDark else WeekGridOuterBorderLight
    val classCellBg = if (isDark) WeekCellClassDark else WeekCellClassLight
    val freeCellBg = if (isDark) WeekCellFreeDark else WeekCellFreeLight
    val dayColBg = if (isDark) WeekDayColBgDark else WeekDayColBgLight
    val todayRowTint = if (isDark) BusYellow.copy(alpha = 0.13f) else BusYellow.copy(alpha = 0.16f)

    // Active period start times so each Period I..VIII header shows its real bell time
    val periodStartLabels = remember(appData, today) {
        val bells = ScheduleEngine.effectiveBellsForDate(appData, today)
        val byIndex = bells.filter { it.t == SlotType.PERIOD && it.k != null }.associateBy { it.k!! }
        (0 until 8).map { idx ->
            byIndex[idx]?.let { ScheduleEngine.formatMinutesClock(it.s, appData.h24) } ?: ""
        }
    }

    val activeScheduleLabel = remember(appData, today) {
        ScheduleEngine.effectiveScheduleNameForDate(appData, today) ?: "Default bells"
    }

    val todayTemporaryEditCount = remember(appData, today, todayWeekdayNumber) {
        if (todayWeekdayNumber !in 1..6) 0
        else (0 until 8).count { pIdx ->
            ScheduleEngine.isWeekGridCellTodayOverride(appData, today, todayWeekdayNumber, pIdx)
        }
    }

    val weeklyClassCount = remember(appData.tt, appData.ov, today) {
        WEEK_DAYS.sumOf { (dayNum, _) ->
            (0 until 8).count { pIdx ->
                ScheduleEngine.weekGridCellText(appData, today, dayNum, pIdx).isNotBlank()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(vScroll)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top summary & quick-update strip
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, gridLineColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = if (isDark) BusYellow else NavyHero,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = activeScheduleLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Tap any cell to edit  •  Swipe right for Periods I–VIII",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "$weeklyClassCount/wk",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                HorizontalDivider(color = gridLineColor.copy(alpha = 0.6f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onScanTimetablePhoto,
                        enabled = !isScanningTimetableImage,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NavyHero,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("week_scan_timetable_photo_button")
                    ) {
                        if (isScanningTimetableImage) {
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
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isScanningTimetableImage) "Scanning…" else "Scan timetable photo",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = { showPasteDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("week_paste_timetable_text_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Paste text", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Framed High-Contrast Table with Sticky Left Day Column
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = freeCellBg,
            border = BorderStroke(1.5.dp, outerBorderColor),
            shadowElevation = if (isDark) 4.dp else 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("week_grid_container")
        ) {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                // LEFT STICKY COLUMN: DAY HEADER + MON..SAT
                Column(modifier = Modifier.width(DAY_COL_WIDTH)) {
                    // Top-left Day corner header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(HEADER_ROW_HEIGHT)
                            .background(NavyHeroTop),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "DAY",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = BusYellow
                        )
                    }

                    HorizontalDivider(thickness = 1.5.dp, color = outerBorderColor)

                    WEEK_DAYS.forEachIndexed { idx, (dayNum, dayLabel) ->
                        val isToday = dayNum == todayWeekdayNumber
                        val nextIsToday = WEEK_DAYS.getOrNull(idx + 1)?.first == todayWeekdayNumber

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(DATA_ROW_HEIGHT)
                                .background(if (isToday) todayRowTint else dayColBg)
                                .testTag("week_row_$dayNum")
                        ) {
                            if (isToday) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(4.dp)
                                        .fillMaxHeight()
                                        .background(BusYellow)
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isToday) {
                                        if (isDark) BusYellow else NavyHero
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (isToday) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = BusYellow
                                    ) {
                                        Text(
                                            text = "TODAY",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = BusYellowDarkInk,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (idx < WEEK_DAYS.lastIndex) {
                            HorizontalDivider(
                                thickness = if (isToday || nextIsToday) 1.5.dp else 1.dp,
                                color = if (isToday || nextIsToday) BusYellow.copy(alpha = 0.85f) else gridLineColor
                            )
                        }
                    }
                }

                // Crisp vertical separator between sticky Day column and scrolling Periods I-VIII
                VerticalDivider(thickness = 1.5.dp, color = outerBorderColor)

                // RIGHT HORIZONTALLY SCROLLABLE PERIOD COLUMNS
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScroll)
                ) {
                    Column {
                        // Period I..VIII Header Row with start bell times
                        Row(
                            modifier = Modifier
                                .height(HEADER_ROW_HEIGHT)
                                .background(NavyHero)
                        ) {
                            DefaultSeedData.ROMAN_PERIODS.forEachIndexed { pIdx, roman ->
                                Column(
                                    modifier = Modifier
                                        .width(PERIOD_COL_WIDTH)
                                        .fillMaxHeight()
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Period $roman",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellow,
                                        maxLines = 1
                                    )
                                    val startStr = periodStartLabels.getOrNull(pIdx).orEmpty()
                                    if (startStr.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = startStr,
                                            style = TabularClockStyle.copy(fontSize = 11.sp),
                                            color = Color.White.copy(alpha = 0.80f),
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (pIdx < 7) {
                                    VerticalDivider(
                                        thickness = 1.dp,
                                        color = Color.White.copy(alpha = 0.24f)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.5.dp, color = outerBorderColor)

                        // Data Rows (Monday - Saturday)
                        WEEK_DAYS.forEachIndexed { dayIdx, (dayNum, _) ->
                            val isToday = dayNum == todayWeekdayNumber
                            val nextIsToday = WEEK_DAYS.getOrNull(dayIdx + 1)?.first == todayWeekdayNumber

                            Row(modifier = Modifier.height(DATA_ROW_HEIGHT)) {
                                for (pIdx in 0 until 8) {
                                    val raw = ScheduleEngine.weekGridCellText(appData, today, dayNum, pIdx)
                                    val isTodayOverride = ScheduleEngine.isWeekGridCellTodayOverride(
                                        appData,
                                        today,
                                        dayNum,
                                        pIdx
                                    )
                                    val parsed = ScheduleEngine.parsePeriodText(raw)
                                    val isFree = parsed.isFree
                                    val hasNotes = !isFree && ScheduleEngine.topicsForClass(appData, raw).isNotEmpty()

                                    val cellBg = when {
                                        isFree && isToday -> if (isDark) Color(0xFF1A2229) else Color(0xFFFAF6E6)
                                        isFree -> freeCellBg
                                        isToday -> if (isDark) Color(0xFF23374B) else Color(0xFFFFFCEB)
                                        else -> classCellBg
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(PERIOD_COL_WIDTH)
                                            .fillMaxHeight()
                                            .background(cellBg)
                                            .clickable { onTapCell(dayNum, pIdx) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("week_cell_${dayNum}_$pIdx")
                                    ) {
                                        if (isTodayOverride) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = BusYellow.copy(alpha = 0.28f),
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .testTag("week_cell_today_badge_${dayNum}_$pIdx")
                                            ) {
                                                Text(
                                                    text = "1d",
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isDark) BusYellow else NavyHero,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        if (hasNotes) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(MintCountdown)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.Center,
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            if (isFree) {
                                                Text(
                                                    text = "Free",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontStyle = FontStyle.Italic,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                        alpha = if (isDark) 0.65f else 0.75f
                                                    )
                                                )
                                            } else {
                                                Text(
                                                    text = parsed.subject,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center
                                                )
                                                parsed.className?.let { cls ->
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = BusYellow
                                                    ) {
                                                        Text(
                                                            text = cls,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = BusYellowDarkInk,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (pIdx < 7) {
                                        VerticalDivider(
                                            thickness = 1.dp,
                                            color = if (isToday) BusYellow.copy(alpha = 0.45f) else gridLineColor
                                        )
                                    }
                                }
                            }

                            if (dayIdx < WEEK_DAYS.lastIndex) {
                                HorizontalDivider(
                                    thickness = if (isToday || nextIsToday) 1.5.dp else 1.dp,
                                    color = if (isToday || nextIsToday) BusYellow.copy(alpha = 0.85f) else gridLineColor
                                )
                            }
                        }
                    }
                }
            }
        }

        // Compact legend footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendSwatch(color = classCellBg, borderColor = gridLineColor, label = "Class")
            LegendSwatch(color = freeCellBg, borderColor = gridLineColor, label = "Free")
            LegendSwatch(color = BusYellow, borderColor = BusYellow, label = "Today")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MintCountdown)
                )
                Text(
                    text = "Has notes",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (todayTemporaryEditCount > 0) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BusYellow.copy(alpha = if (isDark) 0.14f else 0.18f),
                border = BorderStroke(1.dp, BusYellow.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("week_today_override_notice")
            ) {
                Text(
                    text = "$todayTemporaryEditCount temporary edit(s) shown on today's row (1d badge) — automatically resets to your permanent timetable tomorrow.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Reset button below Weekly Timetable with Yes/No confirmation popup
        OutlinedButton(
            onClick = { showResetConfirmDialog = true },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("week_reset_default_timetable_button")
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Reset to default timetable",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = null,
                    tint = if (isDark) BusYellow else NavyHero
                )
            },
            title = {
                Text(
                    text = "Reset weekly timetable?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Bring back your saved default teacher timetable and clear any temporary edits? Your class notes, bell timings, and holidays will stay untouched.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        onResetWeeklyTimetable()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier.testTag("week_reset_confirm_yes_button")
                ) {
                    Text("Yes", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirmDialog = false },
                    modifier = Modifier.testTag("week_reset_confirm_no_button")
                ) {
                    Text("No")
                }
            },
            modifier = Modifier.testTag("week_reset_confirm_dialog")
        )
    }

    if (showPasteDialog) {
        PasteTimetableTextDialog(
            onDismiss = { showPasteDialog = false },
            onParse = { raw ->
                showPasteDialog = false
                onParseTimetableText(raw)
            }
        )
    }
}

@Composable
private fun LegendSwatch(
    color: Color,
    borderColor: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = color,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.size(12.dp)
        ) {}
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
