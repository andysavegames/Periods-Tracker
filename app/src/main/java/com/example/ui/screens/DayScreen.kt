package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ResolvedDaySlot
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.SlotType
import com.example.ui.components.MonthlyCalendarCard
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.EditedBadgeBgDark
import com.example.ui.theme.EditedBadgeBgLight
import com.example.ui.theme.EditedBadgeTextDark
import com.example.ui.theme.EditedBadgeTextLight
import com.example.ui.theme.NavyHero
import com.example.ui.theme.TabularClockStyle
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
fun DayScreen(
    appData: AppData,
    selectedDate: LocalDate,
    now: LocalDateTime,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onSelectDate: (LocalDate) -> Unit = {},
    onJumpToToday: () -> Unit,
    onToggleNoSchool: (Boolean) -> Unit,
    onSelectBellSchedule: (String?) -> Unit,
    onTapPeriod: (Int) -> Unit,
    onResetDayChanges: () -> Unit,
    modifier: Modifier = Modifier
) {
    val today = now.toLocalDate()
    val iso = ScheduleEngine.isoDate(selectedDate)
    val isSunday = selectedDate.dayOfWeek == DayOfWeek.SUNDAY
    val holidayRangeName = ScheduleEngine.isInHolidayRange(appData, selectedDate)
    val manualNoSchool = appData.hol[iso] == true
    val (isNoSchool, noSchoolReason) = ScheduleEngine.isNoSchool(appData, selectedDate)
    val dateOverrideSchedule = ScheduleEngine.dateOverrideScheduleName(appData, selectedDate)
    val activeGlobalSchedule = ScheduleEngine.effectiveActiveProfileName(appData)
    val effectiveScheduleLabel = when {
        dateOverrideSchedule != null -> "$dateOverrideSchedule (this day)"
        activeGlobalSchedule != null -> "$activeGlobalSchedule (active)"
        else -> "Default"
    }
    val slots = remember(appData, selectedDate, now.minute, now.hour) {
        ScheduleEngine.buildDaySlots(appData, selectedDate, now)
    }

    var scheduleDropdownExpanded by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showMonthCalendar by remember { mutableStateOf(false) }

    val isDark = when (appData.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Day navigator card
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = onPrevDay,
                                modifier = Modifier.testTag("day_prev_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.cd_prev_day)
                                )
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = ScheduleEngine.formatDaySelectorTitle(selectedDate, today),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = ScheduleEngine.formatDaySelectorSubtitle(selectedDate),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = onNextDay,
                                modifier = Modifier.testTag("day_next_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.cd_next_day)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showMonthCalendar = !showMonthCalendar },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("day_month_calendar_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = "Toggle monthly calendar",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (showMonthCalendar) "Hide month view" else "Month view",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            if (selectedDate != today) {
                                Spacer(modifier = Modifier.width(8.dp))
                                TextButton(
                                    onClick = onJumpToToday,
                                    modifier = Modifier.testTag("day_jump_today_button")
                                ) {
                                    Text("Back to Today")
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = showMonthCalendar,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            MonthlyCalendarCard(
                                appData = appData,
                                selectedDate = selectedDate,
                                today = today,
                                onSelectDate = { picked ->
                                    onSelectDate(picked)
                                }
                            )
                        }

                        // No school switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No school on this day",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (isSunday) {
                                    Text(
                                        text = "Sunday is always a non-school day",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (holidayRangeName != null) {
                                    Text(
                                        text = "Inside holiday: $holidayRangeName",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = isNoSchool,
                                enabled = !isSunday && holidayRangeName == null,
                                onCheckedChange = onToggleNoSchool,
                                modifier = Modifier.testTag("day_no_school_switch")
                            )
                        }

                        // Bell schedule selector dropdown
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Bell schedule",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Box {
                                OutlinedButton(
                                    onClick = { scheduleDropdownExpanded = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("day_bell_schedule_dropdown")
                                ) {
                                    Text(effectiveScheduleLabel)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Choose bell schedule"
                                    )
                                }
                                DropdownMenu(
                                    expanded = scheduleDropdownExpanded,
                                    onDismissRequest = { scheduleDropdownExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (activeGlobalSchedule != null) {
                                                    "Follow active ($activeGlobalSchedule)"
                                                } else {
                                                    "Default"
                                                }
                                            )
                                        },
                                        onClick = {
                                            scheduleDropdownExpanded = false
                                            onSelectBellSchedule(null)
                                        }
                                    )
                                    appData.prof.keys.sorted().forEach { name ->
                                        DropdownMenuItem(
                                            text = { Text(name) },
                                            onClick = {
                                                scheduleDropdownExpanded = false
                                                onSelectBellSchedule(name)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isNoSchool) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                                imageVector = Icons.Outlined.EventBusy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "No school on this day",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            noSchoolReason?.let { reason ->
                                Text(
                                    text = reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                items(slots, key = { "${it.slot.t}_${it.slot.k}_${it.slot.s}" }) { resolved ->
                    DaySlotRow(
                        resolved = resolved,
                        use24h = appData.h24,
                        isDark = isDark,
                        onTapPeriod = {
                            if (resolved.slot.t == SlotType.PERIOD && resolved.slot.k != null) {
                                onTapPeriod(resolved.slot.k)
                            }
                        }
                    )
                }
            }

            // Reset this day's changes button
            val hasDayOverrides = appData.ov.containsKey(iso) ||
                manualNoSchool ||
                appData.sched.containsKey(iso) ||
                appData.pn.keys.any { it.startsWith("$iso-") }

            if (!isSunday) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showResetConfirm = true },
                        enabled = hasDayOverrides,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("day_reset_changes_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reset this day's changes")
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset this day's changes?") },
            text = { Text("This will remove all one-day period edits, notes, no-school flag, and custom bell schedule for ${ScheduleEngine.formatDaySelectorSubtitle(selectedDate)}.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetDayChanges()
                    }
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DaySlotRow(
    resolved: ResolvedDaySlot,
    use24h: Boolean,
    isDark: Boolean,
    onTapPeriod: () -> Unit
) {
    val isPeriod = resolved.slot.t == SlotType.PERIOD && resolved.slot.k != null
    val isFree = resolved.parsed?.isFree == true
    val timeText = "${ScheduleEngine.formatMinutesClock(resolved.slot.s, use24h)} – ${ScheduleEngine.formatMinutesClock(resolved.slot.e, use24h)}"

    val containerColor = when {
        resolved.isCurrent -> NavyHero
        !isPeriod -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.surface
    }
    val primaryTextColor = if (resolved.isCurrent) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (resolved.isCurrent) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    val border = if (resolved.isCurrent) BorderStroke(2.dp, BusYellow) else null

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = if (resolved.isCurrent) 4.dp else 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isPeriod) {
                    Modifier
                        .clickable(onClick = onTapPeriod)
                        .testTag("day_period_card_${resolved.slot.k}")
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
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
                    Text(
                        text = resolved.slotTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (resolved.isCurrent) BusYellow else MaterialTheme.colorScheme.primary
                    )
                    if (resolved.isCurrent) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = BusYellow
                        ) {
                            Text(
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BusYellowDarkInk,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (resolved.isEdited) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isDark) EditedBadgeBgDark else EditedBadgeBgLight
                        ) {
                            Text(
                                text = "edited",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) EditedBadgeTextDark else EditedBadgeTextLight,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = timeText,
                    style = TabularClockStyle,
                    color = secondaryTextColor
                )
            }

            if (isPeriod) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (isFree) {
                        Text(
                            text = "Free period",
                            style = MaterialTheme.typography.titleMedium,
                            fontStyle = FontStyle.Italic,
                            color = secondaryTextColor
                        )
                    } else {
                        val parsed = resolved.parsed!!
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = parsed.subject,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = primaryTextColor
                            )
                            parsed.className?.let { cls ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BusYellow
                                ) {
                                    Text(
                                        text = cls,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellowDarkInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.cd_edit_period),
                        tint = secondaryTextColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                resolved.note?.let { note ->
                    val matchingTopic = resolved.lastTopic?.takeIf {
                        it.t.trim().equals(note.trim(), ignoreCase = true)
                    }
                    Text(
                        text = if (matchingTopic != null) {
                            "Note: $note (${matchingTopic.d})"
                        } else {
                            "Note: $note"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (resolved.isCurrent) BusYellow.copy(alpha = 0.95f) else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Medium
                    )
                }

                resolved.lastTopic?.let { topic ->
                    val alreadyShownAsNote = resolved.note?.trim().equals(topic.t.trim(), ignoreCase = true)
                    if (!alreadyShownAsNote) {
                        Text(
                            text = "Last topic: ${topic.t} (${topic.d})",
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    }
                }
            }
        }
    }
}
