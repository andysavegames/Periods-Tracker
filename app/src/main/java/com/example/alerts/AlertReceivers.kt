package com.example.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.TimetableRepository
import com.example.domain.ScheduleEngine
import com.example.widget.PeriodWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

private const val RECEIVER_LOG_TAG = "PeriodTimerReceiver"

/**
 * Receives exact slot-start / pre-end alarms and slot-boundary UI refresh triggers.
 */
class PeriodAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = TimetableRepository(appContext)
                val data = repo.getSnapshot()
                val now = LocalDateTime.now()

                if (intent.action == DeepLinkActions.BROADCAST_PERIOD_ALARM) {
                    val alarmDate = intent.getStringExtra(DeepLinkActions.EXTRA_ALARM_DATE_ISO)
                    val todayIso = ScheduleEngine.isoDate(now.toLocalDate())
                    val isMuted = data.mutedDate != null && (data.mutedDate == alarmDate || data.mutedDate == todayIso)
                    if (data.notif && !isMuted) {
                        val id = intent.getIntExtra(DeepLinkActions.EXTRA_ALARM_ID, 1001)
                        val title = intent.getStringExtra(DeepLinkActions.EXTRA_ALARM_TITLE).orEmpty()
                        val body = intent.getStringExtra(DeepLinkActions.EXTRA_ALARM_BODY).orEmpty()
                        if (title.isNotBlank()) {
                            val chimeStyle = BellChimeStyle.fromId(data.chimeStyle)
                            val useCustomAudio = data.snd && chimeStyle != BellChimeStyle.DEFAULT
                            NotificationHelper.showPeriodAlert(
                                context = appContext,
                                notificationId = id,
                                title = title,
                                body = body,
                                withSound = data.snd && !useCustomAudio
                            )
                            if (useCustomAudio) {
                                BellAudioAnnouncer.playChime(
                                    context = appContext,
                                    style = chimeStyle,
                                    customUriString = data.customChimeUri
                                )
                            }
                            if (data.voiceAnnounce) {
                                val script = BellAudioAnnouncer.buildSpokenScript(title, body)
                                BellAudioAnnouncer.speakAnnouncement(appContext, script)
                            }
                        }
                    }
                }

                // Refresh live lock-screen notification (auto-show/hide by school hours),
                // widgets, and only the next boundary alarm (skips full 7-day alarm rebuild unless date/settings changed)
                AlertScheduler.syncAllSystemSurfaces(
                    context = appContext,
                    data = data,
                    now = now,
                    forceRescheduleAlarms = false
                )
            } catch (t: Throwable) {
                Log.e(RECEIVER_LOG_TAG, "PeriodAlertReceiver sync failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Handles one-tap notification actions directly from the lock screen without unlocking.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DeepLinkActions.BROADCAST_TOGGLE_MUTE_TODAY) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = TimetableRepository(appContext)
                val updated = repo.toggleMuteForDate(LocalDate.now())
                AlertScheduler.syncAllSystemSurfaces(appContext, updated, LocalDateTime.now())
            } catch (t: Throwable) {
                Log.e(RECEIVER_LOG_TAG, "NotificationActionReceiver failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Reschedules alerts and refreshes widgets on device reboot, time/timezone changes, or app update.
 */
class BootAndTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = TimetableRepository(appContext)
                val data = repo.getSnapshot()
                AlertScheduler.syncAllSystemSurfaces(appContext, data, LocalDateTime.now())
            } catch (t: Throwable) {
                Log.e(RECEIVER_LOG_TAG, "BootAndTimeReceiver sync failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * Daily WorkManager safety-net job to keep the 7-day rolling alarm window populated.
 */
class DailyRescheduleWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val repo = TimetableRepository(applicationContext)
            val data = repo.getSnapshot()
            AlertScheduler.syncAllSystemSurfaces(applicationContext, data, LocalDateTime.now())
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
