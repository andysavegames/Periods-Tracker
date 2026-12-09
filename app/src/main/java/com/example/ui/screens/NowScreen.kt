package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ComputerLabLiveStatus
import com.example.domain.HeroStyle
import com.example.domain.LiveSchedulePhase
import com.example.domain.LiveScheduleState
import com.example.domain.ScheduleEngine
import com.example.domain.UpNextInfo
import com.example.model.AppData
import com.example.ui.components.NowComputerLabStatusCard
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.CountdownHeroStyle
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHero
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.TabularClockStyle
import com.example.ui.theme.TealRelaxedBottom
import com.example.ui.theme.TealRelaxedTop
import java.time.LocalDate

@Composable
fun NowScreen(
    appData: AppData,
    liveState: LiveScheduleState,
    needsNotificationPermission: Boolean,
    needsExactAlarmPermission: Boolean,
    showBackupNudge: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenNotesAndTopic: () -> Unit,
    onTapUpNextPeriod: (Int) -> Unit,
    onOpenWidgetView: () -> Unit,
    onToggleMuteToday: () -> Unit,
    onCopyBackupFromNudge: () -> Unit,
    onDismissBackupNudge: () -> Unit,
    onSelectActiveBellSchedule: (String?) -> Unit = {},
    onOpenBellSettings: () -> Unit = {},
    liveLabStatus: ComputerLabLiveStatus? = null,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Permission helper cards if needed
            if (needsNotificationPermission && appData.notif) {
                PermissionCard(
                    title = "Enable bell notifications",
                    body = "Allow notifications so Period Timer alerts you at every bell and displays the live countdown on your lock screen.",
                    buttonLabel = "Allow",
                    testTag = "grant_notification_permission_button",
                    onClick = onRequestNotificationPermission
                )
            } else if (needsExactAlarmPermission && appData.notif) {
                PermissionCard(
                    title = "Allow exact bell alarms",
                    body = "Grant Alarms & reminders access so bells ring on the exact minute even when the phone is locked or idle.",
                    buttonLabel = "Settings",
                    testTag = "grant_exact_alarm_button",
                    onClick = onOpenExactAlarmSettings
                )
            }

            // Backup prompt banner after major schedule changes
            AnimatedVisibility(visible = showBackupNudge) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Backup,
                            contentDescription = "Backup reminder",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Schedule updated — save a quick backup?",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onCopyBackupFromNudge,
                            modifier = Modifier.testTag("nudge_backup_button")
                        ) {
                            Text("Backup")
                        }
                        TextButton(
                            onClick = onDismissBackupNudge,
                            modifier = Modifier.testTag("nudge_dismiss_button")
                        ) {
                            Text("Later")
                        }
                    }
                }
            }

            // Muted today status chip if active
            if (liveState.isMutedToday) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsOff,
                            contentDescription = "Alerts muted today",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Bell alerts are muted for today",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onToggleMuteToday,
                            modifier = Modifier.testTag("unmute_today_banner_button")
                        ) {
                            Text("Unmute")
                        }
                    }
                }
            }

            // Active bell schedule chip with one-tap quick switcher
            ActiveBellQuickSwitcherBar(
                appData = appData,
                today = liveState.now.toLocalDate(),
                onSelectSchedule = onSelectActiveBellSchedule,
                onOpenBellSettings = onOpenBellSettings,
                modifier = Modifier.fillMaxWidth()
            )

            // Main Hero Card
            HeroLiveCard(
                appData = appData,
                liveState = liveState,
                modifier = Modifier.fillMaxWidth()
            )

            // Computer Lab Free / Busy live status card (shown during Class 3–5 periods when enabled)
            liveLabStatus?.let { labStatus ->
                NowComputerLabStatusCard(
                    status = labStatus,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Up Next Card (redesigned for instant hallway clarity)
            liveState.upNext?.let { upNext ->
                UpNextCard(
                    upNext = upNext,
                    onTapPeriod = onTapUpNextPeriod,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Action Buttons row (Notes & Topic only during a class period + Widget view)
            val isActiveClass = (liveState.phase as? LiveSchedulePhase.InSlot)?.isActiveClass == true
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isActiveClass) {
                    Button(
                        onClick = onOpenNotesAndTopic,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BusYellow,
                            contentColor = BusYellowDarkInk
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("notes_and_topic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.EditNote,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Notes and topic for this class",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        onClick = onOpenWidgetView,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("widget_view_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Widget view",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onToggleMuteToday,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("mute_today_quick_button")
                    ) {
                        Icon(
                            imageVector = if (liveState.isMutedToday) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                            contentDescription = if (liveState.isMutedToday) "Unmute today's alerts" else "Mute today's alerts",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (liveState.isMutedToday) "Unmute" else "Mute today",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Extra space at bottom so watermark never crowds content
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun HeroLiveCard(
    appData: AppData,
    liveState: LiveScheduleState,
    modifier: Modifier = Modifier
) {
    val isNavy = liveState.heroStyle == HeroStyle.NAVY_CLASS
    val gradientColors = if (isNavy) {
        listOf(NavyHeroTop, NavyHeroBottom)
    } else {
        listOf(TealRelaxedTop, TealRelaxedBottom)
    }
    val accentColor = if (isNavy) BusYellow else MintCountdown

    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        color = Color.Transparent,
        modifier = modifier.testTag("now_hero_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(gradientColors))
                .padding(22.dp)
        ) {
            when (val phase = liveState.phase) {
                is LiveSchedulePhase.NoSchool -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroStatusPill(
                            text = phase.reason ?: "Holiday",
                            accentColor = MintCountdown
                        )
                        Text(
                            text = "No school today",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        phase.nextSchoolDay?.let { next ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.School,
                                        contentDescription = null,
                                        tint = MintCountdown,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = next.formattedSummary,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                is LiveSchedulePhase.BeforeSchool -> {
                    val startStr = ScheduleEngine.formatMinutesClock(phase.firstSlot.s, appData.h24)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroStatusPill(
                            text = "Starts at $startStr",
                            accentColor = BusYellow
                        )
                        Text(
                            text = "School starts soon",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        Text(
                            text = ScheduleEngine.formatCountdown(phase.remainingSeconds),
                            style = CountdownHeroStyle,
                            color = accentColor,
                            modifier = Modifier.testTag("hero_countdown_text")
                        )
                        Text(
                            text = "First slot: ${phase.firstSlotLabel}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                }

                is LiveSchedulePhase.InSlot -> {
                    val timeRange = "${ScheduleEngine.formatMinutesClock(phase.slot.s, appData.h24)} – ${ScheduleEngine.formatMinutesClock(phase.slot.e, appData.h24)}"
                    val animatedProgress by animateFloatAsState(
                        targetValue = phase.progress,
                        animationSpec = spring(stiffness = 220f),
                        label = "slot_progress"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeroStatusPill(
                                text = phase.slotDisplayName,
                                accentColor = accentColor
                            )
                            Text(
                                text = timeRange,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.82f)
                            )
                        }

                        if (phase.isActiveClass) {
                            val parsed = phase.parsedPeriod!!
                            Text(
                                text = parsed.subject,
                                style = MaterialTheme.typography.displayLarge,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("hero_subject_text")
                            )
                            parsed.className?.let { cls ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = BusYellow
                                ) {
                                    Text(
                                        text = "Go to class $cls",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellowDarkInk,
                                        modifier = Modifier
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                            .testTag("hero_class_chip")
                                    )
                                }
                            }
                        } else {
                            val label = if (phase.parsedPeriod?.isFree == true) "Free period" else phase.slotDisplayName
                            Text(
                                text = label,
                                style = MaterialTheme.typography.displaySmall,
                                color = Color.White,
                                modifier = Modifier.testTag("hero_subject_text")
                            )
                        }

                        Text(
                            text = ScheduleEngine.formatCountdown(phase.remainingSeconds),
                            style = CountdownHeroStyle,
                            color = accentColor,
                            modifier = Modifier.testTag("hero_countdown_text")
                        )

                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = accentColor,
                            trackColor = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        if (phase.note != null || phase.lastTopic != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                phase.note?.let { note ->
                                    val matchingTopic = phase.lastTopic?.takeIf {
                                        it.t.trim().equals(note.trim(), ignoreCase = true)
                                    }
                                    Row(verticalAlignment = Alignment.Top) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                                            contentDescription = "Period note",
                                            tint = accentColor,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (matchingTopic != null) {
                                                "Note: $note (${matchingTopic.d})"
                                            } else {
                                                "Note: $note"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White
                                        )
                                    }
                                }
                                phase.lastTopic?.let { topic ->
                                    val alreadyShownAsNote = phase.note?.trim().equals(topic.t.trim(), ignoreCase = true)
                                    if (!alreadyShownAsNote) {
                                        Row(verticalAlignment = Alignment.Top) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                                contentDescription = "Last topic covered",
                                                tint = accentColor,
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Last topic: ${topic.t} (${topic.d})",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White.copy(alpha = 0.92f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is LiveSchedulePhase.BetweenSlots -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroStatusPill(
                            text = "Between slots",
                            accentColor = MintCountdown
                        )
                        Text(
                            text = "Break",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        Text(
                            text = ScheduleEngine.formatCountdown(phase.remainingSeconds),
                            style = CountdownHeroStyle,
                            color = MintCountdown,
                            modifier = Modifier.testTag("hero_countdown_text")
                        )
                    }
                }

                is LiveSchedulePhase.SchoolOver -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroStatusPill(
                            text = "Done for today",
                            accentColor = MintCountdown
                        )
                        Text(
                            text = "School over",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        phase.nextSchoolDay?.let { next ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = MintCountdown,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = next.formattedSummary,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White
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

@Composable
private fun HeroStatusPill(
    text: String,
    accentColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@Composable
private fun UpNextCard(
    upNext: UpNextInfo,
    onTapPeriod: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasDirectClass = !upNext.isNonClassSlot && upNext.parsedPeriod != null
    val borderStroke = if (hasDirectClass) {
        BorderStroke(1.5.dp, BusYellow)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = borderStroke,
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = modifier.testTag("up_next_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top bar: UP NEXT + live relative minutes + exact bell start time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "UP NEXT",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${formatRelativeMinutes(upNext.minutesUntilStart)}  •  ${upNext.startTimeFormatted}",
                        style = TabularClockStyle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("up_next_time_badge")
                    )
                }
            }

            if (hasDirectClass) {
                val parsed = upNext.parsedPeriod!!
                NextClassWayfindingRow(
                    periodBadge = upNext.periodShortLabel,
                    durationLabel = "${upNext.durationMinutes}m",
                    subject = parsed.subject,
                    className = parsed.className,
                    timeWindow = "${upNext.startTimeFormatted} – ${upNext.endTimeFormatted}",
                    note = upNext.note,
                    lastTopic = upNext.lastTopic?.let { "${it.t} (${it.d})" },
                    onClick = upNext.slot.k?.let { idx -> { onTapPeriod(idx) } },
                    testTag = "up_next_class_row"
                )
            } else {
                // Calm strip for Free Period / Recess / Assembly / Reading
                val breakLabel = if (upNext.parsedPeriod?.isFree == true) {
                    "${upNext.slotDisplayName}  •  Free period"
                } else {
                    upNext.slotDisplayName
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (upNext.slot.k != null) {
                                Modifier.clickable { onTapPeriod(upNext.slot.k) }
                            } else Modifier
                        )
                        .testTag("up_next_break_strip")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondary
                        ) {
                            Text(
                                text = upNext.periodShortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = breakLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "${upNext.startTimeFormatted} – ${upNext.endTimeFormatted} (${upNext.durationMinutes} min)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                // Clear separated spotlight for the Next Actual Class to Attend
                upNext.nextClassAfterSlot?.let { ptr ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "NEXT CLASS TO ATTEND",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${formatRelativeMinutes(ptr.minutesUntilStart)}  •  ${ptr.startTimeFormatted}",
                            style = TabularClockStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    NextClassWayfindingRow(
                        periodBadge = ptr.periodShortLabel,
                        durationLabel = "${(ptr.slot.e - ptr.slot.s).coerceAtLeast(1)}m",
                        subject = ptr.parsed.subject,
                        className = ptr.parsed.className,
                        timeWindow = "${ptr.slotDisplayName}  •  ${ptr.startTimeFormatted}",
                        note = null,
                        lastTopic = null,
                        onClick = ptr.slot.k?.let { idx -> { onTapPeriod(idx) } },
                        testTag = "up_next_following_class_row"
                    )
                }
            }
        }
    }
}

@Composable
private fun NextClassWayfindingRow(
    periodBadge: String,
    durationLabel: String,
    subject: String,
    className: String?,
    timeWindow: String,
    note: String?,
    lastTopic: String?,
    onClick: (() -> Unit)?,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Left Navy Period Pillar
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NavyHero,
                    modifier = Modifier.width(58.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = "PER",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                        Text(
                            text = periodBadge,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = BusYellow,
                            maxLines = 1
                        )
                        Text(
                            text = durationLabel,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.75f)
                        )
                    }
                }

                // Middle Subject & Bell Window
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = subject,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = timeWindow,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Right High-Visibility Bus-Yellow Destination Class Tile
                if (!className.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BusYellow
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "GO TO",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = BusYellowDarkInk.copy(alpha = 0.78f)
                            )
                            Text(
                                text = className,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = BusYellowDarkInk
                            )
                        }
                    }
                }
            }

            if (!note.isNullOrBlank() || !lastTopic.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (!note.isNullOrBlank()) {
                        Text(
                            text = "Note: $note",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (!lastTopic.isNullOrBlank() && !note?.trim().equals(lastTopic.trim(), ignoreCase = true)) {
                        Text(
                            text = "Last topic: $lastTopic",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun formatRelativeMinutes(mins: Int): String = when {
    mins <= 0 -> "Starting now"
    mins < 60 -> "In $mins min"
    else -> {
        val h = mins / 60
        val m = mins % 60
        if (m == 0) "In ${h}h" else "In ${h}h ${m}m"
    }
}

@Composable
private fun PermissionCard(
    title: String,
    body: String,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                tint = BusYellow,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag(testTag)
            ) {
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun ActiveBellQuickSwitcherBar(
    appData: AppData,
    today: LocalDate,
    onSelectSchedule: (String?) -> Unit,
    onOpenBellSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val dateOverride = ScheduleEngine.dateOverrideScheduleName(appData, today)
    val activeGlobal = ScheduleEngine.effectiveActiveProfileName(appData)
    val defaultName = remember(appData.bells, appData.h24) {
        ScheduleEngine.defaultScheduleDisplayName(appData)
    }
    val todayBells = remember(appData, today) {
        ScheduleEngine.effectiveBellsForDate(appData, today)
    }
    val todaySpan = remember(todayBells, appData.h24) {
        ScheduleEngine.scheduleTimeSpanLabel(todayBells, appData.h24)
    }
    val activeTitle = when {
        dateOverride != null -> "Today only: $dateOverride"
        activeGlobal != null -> "Bell: $activeGlobal"
        else -> "Bell: $defaultName"
    }
    val effectiveNameForToday = dateOverride ?: activeGlobal

    Box(modifier = modifier) {
        Surface(
            onClick = { menuExpanded = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("now_active_bell_switcher_chip")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BusYellow,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Active bell schedule",
                            tint = BusYellowDarkInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (todaySpan.isNotEmpty()) {
                        Text(
                            text = todaySpan,
                            style = TabularClockStyle.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "Switch",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Switch active bell schedule",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier.testTag("now_active_bell_dropdown_menu")
        ) {
            val defaultSpan = ScheduleEngine.scheduleTimeSpanLabel(appData.bells, appData.h24)
            val isDefaultSelected = effectiveNameForToday == null
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = defaultName,
                            fontWeight = if (isDefaultSelected) FontWeight.Bold else FontWeight.Normal
                        )
                        if (defaultSpan.isNotEmpty()) {
                            Text(
                                text = defaultSpan,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                leadingIcon = if (isDefaultSelected) {
                    {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Active",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else null,
                onClick = {
                    menuExpanded = false
                    onSelectSchedule(null)
                },
                modifier = Modifier.testTag("now_bell_option_default")
            )

            appData.prof.keys.sorted().forEach { name ->
                val slots = appData.prof[name].orEmpty()
                val span = ScheduleEngine.scheduleTimeSpanLabel(slots, appData.h24)
                val isSelected = effectiveNameForToday == name
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = name,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (span.isNotEmpty()) {
                                Text(
                                    text = span,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Active",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else null,
                    onClick = {
                        menuExpanded = false
                        onSelectSchedule(name)
                    },
                    modifier = Modifier.testTag("now_bell_option_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}")
                )
            }

            HorizontalDivider()

            DropdownMenuItem(
                text = {
                    Text(
                        text = "Edit bell times in Settings",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = {
                    menuExpanded = false
                    onOpenBellSettings()
                },
                modifier = Modifier.testTag("now_bell_open_settings_option")
            )
        }
    }
}
