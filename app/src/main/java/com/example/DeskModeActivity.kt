package com.example

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.TimetableRepository
import com.example.domain.HeroStyle
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.model.DefaultSeedData
import com.example.ui.theme.BusYellow
import com.example.ui.theme.BusYellowDarkInk
import com.example.ui.theme.CountdownDeskStyle
import com.example.ui.theme.MintCountdown
import com.example.ui.theme.NavyHeroBottom
import com.example.ui.theme.NavyHeroTop
import com.example.ui.theme.PeriodTimerTheme
import com.example.ui.theme.TealRelaxedBottom
import com.example.ui.theme.TealRelaxedTop
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/**
 * Full-screen minimal Widget View / Lock-Screen Desk Mode.
 * Keeps the screen awake while open and supports read-only display over the lock screen.
 */
class DeskModeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val repo = TimetableRepository(applicationContext)

        setContent {
            val appData by repo.appDataFlow.collectAsStateWithLifecycle(
                initialValue = DefaultSeedData.createDefaultAppData()
            )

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

            PeriodTimerTheme(themeMode = appData.theme) {
                DeskModeScreen(
                    appData = appData,
                    now = now,
                    onExit = { finish() }
                )
            }
        }
    }
}

@Composable
private fun DeskModeScreen(
    appData: AppData,
    now: LocalDateTime,
    onExit: () -> Unit
) {
    val live = remember(appData, now) { ScheduleEngine.evaluateLiveState(appData, now) }
    val isNavy = live.heroStyle == HeroStyle.NAVY_CLASS
    val gradient = if (isNavy) listOf(NavyHeroTop, NavyHeroBottom) else listOf(TealRelaxedTop, TealRelaxedBottom)
    val accent = if (isNavy) BusYellow else MintCountdown

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(gradient))
            .safeDrawingPadding()
            .padding(24.dp)
    ) {
        // Top bar: clock + Exit button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = appData.teacher.ifBlank { "Period Timer" },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Text(
                    text = "${ScheduleEngine.formatHeaderDate(now.toLocalDate())}  •  ${ScheduleEngine.formatCurrentClock(now.toLocalTime(), appData.h24)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }

            FilledTonalButton(
                onClick = onExit,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("desk_mode_exit_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.cd_exit_widget_view)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Exit")
            }
        }

        // Center Hero Display
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (val phase = live.phase) {
                is LiveSchedulePhase.NoSchool -> {
                    Text(
                        text = "No school today",
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    phase.nextSchoolDay?.let { next ->
                        Text(
                            text = next.formattedSummary,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MintCountdown,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is LiveSchedulePhase.BeforeSchool -> {
                    Text(
                        text = "School starts soon",
                        style = MaterialTheme.typography.displaySmall,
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
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    if (phase.isActiveClass) {
                        val parsed = phase.parsedPeriod!!
                        Text(
                            text = parsed.subject,
                            style = MaterialTheme.typography.displayLarge,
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
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = BusYellowDarkInk,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }
                        }
                    } else {
                        val label = if (phase.parsedPeriod?.isFree == true) "Free period" else phase.slotDisplayName
                        Text(
                            text = label,
                            style = MaterialTheme.typography.displayLarge,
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
                            .fillMaxWidth(0.85f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                    )
                }

                is LiveSchedulePhase.BetweenSlots -> {
                    Text(
                        text = "Break",
                        style = MaterialTheme.typography.displayLarge,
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
                        style = MaterialTheme.typography.displayLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    phase.nextSchoolDay?.let { next ->
                        Text(
                            text = next.formattedSummary,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MintCountdown,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Bottom Up Next wayfinding banner
        live.upNext?.let { next ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.White.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = "NEXT  •  ${next.periodShortLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                                color = Color.White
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
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = BusYellowDarkInk,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = BusYellow,
                                modifier = Modifier.weight(1f)
                            )
                            nc.parsed.className?.let { cls ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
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
                                text = nc.startTimeFormatted,
                                style = MaterialTheme.typography.labelMedium,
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
