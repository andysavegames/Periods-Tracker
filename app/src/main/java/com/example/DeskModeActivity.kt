package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DesktopAccessDisabled
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alerts.AlertScheduler
import com.example.alerts.DeepLinkActions
import com.example.data.TimetableRepository
import com.example.domain.ComputerLabComparator
import com.example.domain.ComputerLabLiveStatus
import com.example.domain.HeroStyle
import com.example.domain.LabFreeRule
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.model.SlotType
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.CountdownDeskStyle
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHero
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.PeriodTimerTheme
import com.example.ui.theme.TealRelaxedBottom
import com.example.ui.theme.TealRelaxedTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Full-screen Widget View / Lock-Screen Desk Mode.
 * Shows the live period countdown, Computer Lab availability card, current class's
 * carried-forward Note / Topic card, and a direct inline "+ Add Topic" modal.
 */
class DeskModeActivity : ComponentActivity() {

    private var openAddTopicTrigger by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        openAddTopicTrigger = intent?.getBooleanExtra(DeepLinkActions.EXTRA_OPEN_ADD_TOPIC, false) == true

        val repo = TimetableRepository(applicationContext)

        setContent {
            val appData by repo.appDataFlow.collectAsStateWithLifecycle(
                initialValue = DefaultSeedData.createDefaultAppData()
            )
            val coroutineScope = rememberCoroutineScope()

            LaunchedEffect(appData.deskLock) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    setShowWhenLocked(appData.deskLock)
                    setTurnScreenOn(appData.deskLock)
                }
            }

            var now by remember { mutableStateOf(LocalDateTime.now()) }
            LaunchedEffect(Unit) {
                while (true) {
                    now = LocalDateTime.now()
                    val msIntoSec = System.currentTimeMillis() % 1000L
                    delay((1000L - msIntoSec).coerceIn(100L, 1000L))
                }
            }

            var statusBanner by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(statusBanner) {
                if (statusBanner != null) {
                    delay(2_600L)
                    statusBanner = null
                }
            }

            PeriodTimerTheme(themeMode = appData.theme) {
                DeskModeScreen(
                    appData = appData,
                    now = now,
                    autoOpenAddTopic = openAddTopicTrigger,
                    onConsumeAutoOpenAddTopic = { openAddTopicTrigger = false },
                    statusBanner = statusBanner,
                    onSaveClassTopic = { classKey, topicText ->
                        coroutineScope.launch {
                            val updated = withContext(Dispatchers.IO) {
                                val saved = repo.addTopicForClass(
                                    classKeyRaw = classKey,
                                    topicText = topicText,
                                    date = LocalDate.now()
                                )
                                AlertScheduler.syncAllSystemSurfaces(
                                    context = applicationContext,
                                    data = saved,
                                    now = LocalDateTime.now(),
                                    forceRescheduleAlarms = false
                                )
                                saved
                            }
                            if (updated.tp.isNotEmpty()) {
                                statusBanner = "Saved topic for $classKey (auto-shows next class)"
                            }
                        }
                    },
                    onExit = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(DeepLinkActions.EXTRA_OPEN_ADD_TOPIC, false)) {
            openAddTopicTrigger = true
        }
    }
}

@Composable
private fun DeskModeScreen(
    appData: AppData,
    now: LocalDateTime,
    autoOpenAddTopic: Boolean,
    onConsumeAutoOpenAddTopic: () -> Unit,
    statusBanner: String?,
    onSaveClassTopic: (classKey: String, topicText: String) -> Unit,
    onExit: () -> Unit
) {
    val live = remember(appData, now) { ScheduleEngine.evaluateLiveState(appData, now) }
    val liveLabStatus = remember(appData, live) { ComputerLabComparator.evaluateLiveStatus(appData, live) }
    val today = now.toLocalDate()
    val nextTodayFreeLab = remember(appData, today, live) {
        if (liveLabStatus != null) null else findUpcomingFreeLabToday(appData, now)
    }

    val activeClassKey = remember(live) {
        val inSlot = live.phase as? LiveSchedulePhase.InSlot
        if (inSlot != null && inSlot.isActiveClass) {
            inSlot.parsedPeriod?.raw?.let { ScheduleEngine.classKey(it) }?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
    }

    val selectableClasses = remember(appData.tt, appData.ov, today, activeClassKey) {
        val ordered = linkedSetOf<String>()
        activeClassKey?.let { ordered.add(it) }
        for (pIdx in 0 until 8) {
            val raw = ScheduleEngine.effectivePeriodText(appData, today, pIdx)
            val key = ScheduleEngine.classKey(raw)
            if (key.isNotEmpty()) ordered.add(key)
        }
        if (ordered.isEmpty()) {
            listOf("1", "2", "3", "4", "5", "6").forEach { d ->
                appData.tt[d].orEmpty().forEach { raw ->
                    val key = ScheduleEngine.classKey(raw)
                    if (key.isNotEmpty()) ordered.add(key)
                }
            }
        }
        ordered.toList()
    }

    var showAddTopicDialog by remember { mutableStateOf(false) }

    LaunchedEffect(autoOpenAddTopic) {
        if (autoOpenAddTopic) {
            showAddTopicDialog = true
            onConsumeAutoOpenAddTopic()
        }
    }

    val isNavy = live.heroStyle == HeroStyle.NAVY_CLASS
    val gradient = if (isNavy) listOf(NavyHeroTop, NavyHeroBottom) else listOf(TealRelaxedTop, TealRelaxedBottom)
    val accent = if (isNavy) BusYellow else MintCountdown

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(gradient))
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar: Teacher + Live Clock + Exit button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appData.teacher.ifBlank { "Period Timer" },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${ScheduleEngine.formatHeaderDate(today)}  •  ${ScheduleEngine.formatCurrentClock(now.toLocalTime(), appData.h24)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                FilledTonalButton(
                    onClick = onExit,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("desk_mode_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_exit_widget_view)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exit")
                }
            }

            // Transient confirmation pill after saving a topic directly from Widget View
            AnimatedVisibility(visible = statusBanner != null) {
                statusBanner?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MintCountdown.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, MintCountdown.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MintCountdown,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Scrollable middle classroom body: Hero Countdown + Free Lab Card + Notes/Topic Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
            ) {
                when (val phase = live.phase) {
                    is LiveSchedulePhase.NoSchool -> {
                        Text(
                            text = "No school today",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        phase.nextSchoolDay?.let { next ->
                            Text(
                                text = next.formattedSummary,
                                style = MaterialTheme.typography.titleLarge,
                                color = MintCountdown,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    is LiveSchedulePhase.BeforeSchool -> {
                        Text(
                            text = "School starts soon",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = ScheduleEngine.formatCountdown(phase.remainingSeconds),
                            style = CountdownDeskStyle,
                            color = accent,
                            maxLines = 1
                        )
                    }

                    is LiveSchedulePhase.InSlot -> {
                        Text(
                            text = phase.slotDisplayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                        if (phase.isActiveClass) {
                            val parsed = phase.parsedPeriod!!
                            Text(
                                text = parsed.subject,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            parsed.className?.let { cls ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = BusYellow
                                ) {
                                    Text(
                                        text = "Go to class $cls",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellowDarkInk,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        } else {
                            val label = if (phase.parsedPeriod?.isFree == true) "Free period" else phase.slotDisplayName
                            Text(
                                text = label,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }

                        Text(
                            text = ScheduleEngine.formatCountdown(phase.remainingSeconds),
                            style = CountdownDeskStyle,
                            color = accent,
                            maxLines = 1,
                            modifier = Modifier.testTag("desk_mode_countdown")
                        )

                        LinearProgressIndicator(
                            progress = { phase.progress },
                            color = accent,
                            trackColor = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                        )
                    }

                    is LiveSchedulePhase.BetweenSlots -> {
                        Text(
                            text = "Break",
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = ScheduleEngine.formatCountdown(phase.remainingSeconds),
                            style = CountdownDeskStyle,
                            color = MintCountdown
                        )
                    }

                    is LiveSchedulePhase.SchoolOver -> {
                        Text(
                            text = "School over",
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        phase.nextSchoolDay?.let { next ->
                            Text(
                                text = next.formattedSummary,
                                style = MaterialTheme.typography.titleLarge,
                                color = MintCountdown,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Computer Lab Free / Busy live card (or next free lab period today)
                if (liveLabStatus != null) {
                    DeskComputerLabCard(status = liveLabStatus)
                } else if (nextTodayFreeLab != null) {
                    DeskNextFreeLabCard(summary = nextTodayFreeLab)
                }

                // Class Notes / Topic Card with direct "+ Add Topic" button
                DeskNotesAndTopicCard(
                    appData = appData,
                    live = live,
                    today = today,
                    activeClassKey = activeClassKey,
                    accent = accent,
                    onAddTopicClick = { showAddTopicDialog = true }
                )
            }

            // Bottom Up Next wayfinding banner
            live.upNext?.let { next ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "NEXT  •  ${next.periodShortLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = if (!next.isNonClassSlot && next.parsedPeriod != null) {
                                        next.parsedPeriod.subject
                                    } else if (next.parsedPeriod?.isFree == true) {
                                        "Free period"
                                    } else {
                                        next.slotDisplayName
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val cls = next.parsedPeriod?.className
                                if (!next.isNonClassSlot && cls != null) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = BusYellow
                                    ) {
                                        Text(
                                            text = "Class $cls",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = BusYellowDarkInk,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = next.startTimeFormatted,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }

                        if (next.isNonClassSlot && next.nextClassAfterSlot != null) {
                            val nc = next.nextClassAfterSlot
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Next class:  Per ${nc.periodShortLabel}  •  ${nc.parsed.subject}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BusYellow,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                nc.parsed.className?.let { cls ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BusYellow
                                    ) {
                                        Text(
                                            text = "Class $cls",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BusYellowDarkInk,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = nc.startTimeFormatted,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BusYellow.copy(alpha = 0.92f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTopicDialog) {
        DeskQuickAddTopicDialog(
            selectableClasses = selectableClasses,
            initialClassKey = activeClassKey ?: selectableClasses.firstOrNull().orEmpty(),
            onDismiss = { showAddTopicDialog = false },
            onSave = { classKey, topicText ->
                showAddTopicDialog = false
                onSaveClassTopic(classKey, topicText)
            }
        )
    }
}

@Composable
private fun DeskComputerLabCard(status: ComputerLabLiveStatus) {
    when (status) {
        is ComputerLabLiveStatus.FreeNow -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MintCountdown.copy(alpha = 0.16f),
                border = BorderStroke(1.4.dp, MintCountdown.copy(alpha = 0.78f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("desk_lab_free_card")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MintCountdown.copy(alpha = 0.24f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Computer,
                                    contentDescription = "Computer Lab free now",
                                    tint = MintCountdown,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Computer Lab is Free Now",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Period ${status.myPeriodRoman}  •  ${status.myClassText}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MintCountdown
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MintCountdown
                        ) {
                            Text(
                                text = "FREE NOW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = NavyHero,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = status.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
        }

        is ComputerLabLiveStatus.BusyNow -> {
            val coral = Color(0xFFFF8A80)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = coral.copy(alpha = 0.16f),
                border = BorderStroke(1.3.dp, coral.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("desk_lab_busy_card")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DesktopAccessDisabled,
                                contentDescription = "Computer Lab busy now",
                                tint = coral,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Computer Lab Busy Now",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "${status.otherTeacherLabel}: ${status.otherSlotText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = coral
                        ) {
                            Text(
                                text = "BUSY",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = NavyHero,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    status.nextFreeToday?.let { nextFree ->
                        Text(
                            text = "Next free lab today: Per ${nextFree.periodRoman} (${nextFree.myClassText}) at ${nextFree.startTimeFormatted}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = BusYellow
                        )
                    }
                }
            }
        }
    }
}

private data class UpcomingFreeLabInfo(
    val periodRoman: String,
    val myClassText: String,
    val startTimeFormatted: String
)

private fun findUpcomingFreeLabToday(
    appData: AppData,
    now: LocalDateTime
): UpcomingFreeLabInfo? {
    if (!appData.labFreeEnabled) return null
    if (!ComputerLabComparator.hasUploadedTimetable(appData.labTeacherTt)) return null
    val today = now.toLocalDate()
    val (noSchool, _) = ScheduleEngine.isNoSchool(appData, today)
    if (noSchool) return null
    val wkKey = ScheduleEngine.weekdayKey(today) ?: return null
    val rule = LabFreeRule.fromId(appData.labFreeRule)
    val nowMinutes = now.hour * 60 + now.minute
    val bells = ScheduleEngine.effectiveBellsForDate(appData, today)
    for (slot in bells) {
        if (slot.t != SlotType.PERIOD || slot.k == null) continue
        if (slot.e <= nowMinutes) continue
        val myText = ScheduleEngine.effectivePeriodText(appData, today, slot.k)
        if (!ComputerLabComparator.isTargetGradeClass3To5(myText)) continue
        val otherText = appData.labTeacherTt[wkKey]?.getOrNull(slot.k)?.trim().orEmpty()
        if (ComputerLabComparator.isOtherSlotLabFree(otherText, rule)) {
            return UpcomingFreeLabInfo(
                periodRoman = DefaultSeedData.ROMAN_PERIODS.getOrElse(slot.k) { "${slot.k + 1}" },
                myClassText = myText,
                startTimeFormatted = ScheduleEngine.formatMinutesClock(slot.s, appData.h24)
            )
        }
    }
    return null
}

@Composable
private fun DeskNextFreeLabCard(summary: UpcomingFreeLabInfo) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MintCountdown.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, MintCountdown.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("desk_lab_upcoming_card")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Computer,
                contentDescription = "Upcoming free lab period",
                tint = MintCountdown,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Next Free Computer Lab Today",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MintCountdown
                )
                Text(
                    text = "Period ${summary.periodRoman}  •  ${summary.myClassText}  at ${summary.startTimeFormatted}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.92f)
                )
            }
        }
    }
}

@Composable
private fun DeskNotesAndTopicCard(
    appData: AppData,
    live: com.example.domain.LiveScheduleState,
    today: LocalDate,
    activeClassKey: String?,
    accent: Color,
    onAddTopicClick: () -> Unit
) {
    val inSlot = live.phase as? LiveSchedulePhase.InSlot
    val resolvedNoteInfo = remember(appData, today, inSlot) {
        if (inSlot != null && inSlot.slot.k != null) {
            ScheduleEngine.effectivePeriodNoteInfo(appData, today, inSlot.slot.k)
        } else {
            null
        }
    }
    val lastTopic = inSlot?.lastTopic

    // If not in an active class, show up to 2 upcoming/today notes so the card stays helpful
    val todayNotesFallback = remember(appData.pn, appData.tp, appData.tt, appData.ov, today, inSlot) {
        if (inSlot != null && inSlot.isActiveClass) {
            emptyList()
        } else {
            (0 until 8).mapNotNull { idx ->
                val raw = ScheduleEngine.effectivePeriodText(appData, today, idx)
                if (raw.isBlank()) return@mapNotNull null
                val note = ScheduleEngine.periodNote(appData, today, idx) ?: return@mapNotNull null
                val roman = DefaultSeedData.ROMAN_PERIODS.getOrElse(idx) { "${idx + 1}" }
                "Per $roman ($raw): $note"
            }.take(2)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("desk_notes_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                        contentDescription = "Class notes and topic",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (activeClassKey != null) {
                            "Note for this class"
                        } else {
                            "Today's class notes"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Button(
                    onClick = onAddTopicClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BusYellow,
                        contentColor = BusYellowDarkInk
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("desk_mode_add_topic_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add class topic",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Add topic",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (inSlot != null && inSlot.isActiveClass) {
                if (resolvedNoteInfo != null) {
                    val dateSuffix = resolvedNoteInfo.sourceDateStamp?.let { " ($it)" }.orEmpty()
                    Text(
                        text = if (resolvedNoteInfo.isFromTopicCarryForward) {
                            "Next class note$dateSuffix:  ${resolvedNoteInfo.text}"
                        } else {
                            "Note:  ${resolvedNoteInfo.text}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                }
                if (lastTopic != null &&
                    !resolvedNoteInfo?.text?.trim().equals(lastTopic.t.trim(), ignoreCase = true)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = "Last topic",
                            tint = accent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(15.dp)
                        )
                        Text(
                            text = "Last topic (${lastTopic.d}):  ${lastTopic.t}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }
                if (resolvedNoteInfo == null && lastTopic == null) {
                    Text(
                        text = "No topic saved for $activeClassKey yet. Tap Add topic to save what you'll teach next class.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            } else if (todayNotesFallback.isNotEmpty()) {
                todayNotesFallback.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = "Tap Add topic to log what you'll teach next class — it auto-appears in Note for this day.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.74f)
                )
            }
        }
    }
}

@Composable
private fun DeskQuickAddTopicDialog(
    selectableClasses: List<String>,
    initialClassKey: String,
    onDismiss: () -> Unit,
    onSave: (classKey: String, topicText: String) -> Unit
) {
    var selectedClass by remember(initialClassKey) { mutableStateOf(initialClassKey) }
    var customClass by remember { mutableStateOf("") }
    var topicText by remember { mutableStateOf("") }

    val effectiveClassKey = selectedClass.ifBlank { customClass.trim().uppercase() }
    val canSave = effectiveClassKey.isNotBlank() && topicText.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Add class topic",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Saved under Topic covered today and automatically shown in Note for this day next time you have this class.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (selectableClasses.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        selectableClasses.forEach { cls ->
                            FilterChip(
                                selected = selectedClass == cls,
                                onClick = { selectedClass = cls },
                                label = { Text(cls, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BusYellow,
                                    selectedLabelColor = BusYellowDarkInk
                                ),
                                modifier = Modifier.testTag("desk_topic_class_chip_$cls")
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = customClass,
                        onValueChange = { customClass = it },
                        label = { Text("Class & Subject") },
                        placeholder = { Text("e.g., COMPUTER 5A") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = topicText,
                    onValueChange = { topicText = it },
                    label = { Text("Topic / what to teach next class") },
                    placeholder = { Text("e.g., Start Scratch loops & draw square") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("desk_quick_topic_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(effectiveClassKey, topicText.trim()) },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BusYellow,
                    contentColor = BusYellowDarkInk
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("desk_quick_topic_save_button")
            ) {
                Text("Save topic", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
