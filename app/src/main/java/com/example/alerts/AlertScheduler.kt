package com.example.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.domain.AlarmSyncFingerprint
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import com.example.widget.PeriodWidgetUpdater
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object AlertScheduler {

    private const val PREFS_NAME = "period_timer_alarm_registry"
    private const val KEY_ALARM_IDS = "scheduled_alarm_ids"
    private const val KEY_SYNC_FINGERPRINT = "scheduled_alarm_fingerprint_v1"
    private const val BOUNDARY_REQUEST_CODE = 990_001
    private const val DAILY_WORK_NAME = "period_timer_daily_reschedule"
    private const val BOUNDARY_SAFETY_OFFSET_MS = 500L

    @Volatile
    private var dailyWorkerEnsured = false

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * Pure battery-optimization planner for the next system-surface wakeup timestamp.
     * - Returns null if both live ongoing notification and home-screen widgets are unused.
     * - When [AppData.ongoingSchoolHoursOnly] is enabled and no widgets are pinned, jumps directly
     *   from SchoolOver/NoSchool to the next school day's first bell slot (zero midnight or Sunday wakeups).
     * - During BeforeSchool, wakes at firstSlot.s so the notification auto-appears right when school starts.
     * - During InSlot/BetweenSlots, wakes at each slot boundary including lastSlot.e so the notification
     *   auto-disappears the instant school is over.
     */
    fun computeNextBoundaryWakeupMillis(
        data: AppData,
        now: LocalDateTime,
        hasPinnedWidgets: Boolean,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!data.ongoing && !hasPinnedWidgets) return null
        val live = ScheduleEngine.evaluateLiveState(data, now, zone)
        if (data.ongoingSchoolHoursOnly &&
            !hasPinnedWidgets &&
            (live.phase is LiveSchedulePhase.SchoolOver || live.phase is LiveSchedulePhase.NoSchool)
        ) {
            return ScheduleEngine.nextSchoolStartEpochMillis(data, now, zone)
        }
        return live.nextRefreshEpochMillis
    }

    fun syncAllSystemSurfaces(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now(),
        forceRescheduleAlarms: Boolean = false
    ) {
        NotificationHelper.ensureChannels(context)

        val useExact = canScheduleExactAlarms(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentFingerprint = AlarmSyncFingerprint.compute(data, now.toLocalDate(), useExact)
        val previousFingerprint = prefs.getString(KEY_SYNC_FINGERPRINT, null)
        if (AlarmSyncFingerprint.shouldRescheduleAlarms(previousFingerprint, currentFingerprint, forceRescheduleAlarms)) {
            rescheduleAlerts(context, data, now)
            prefs.edit().putString(KEY_SYNC_FINGERPRINT, currentFingerprint).apply()
        } else {
            // Lightweight update: advance only the single next boundary wakeup without rebuilding all 7-day alarms
            scheduleNextBoundaryRefresh(context, data, now)
        }

        NotificationHelper.updateOngoingNotification(context, data, now)
        PeriodWidgetUpdater.updateAllWidgets(context, data, now)
        ensureDailySafetyNetWorker(context)
    }

    fun rescheduleAlerts(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelAllScheduledAlarms(context, alarmManager)

        val useExact = canScheduleExactAlarms(context)
        val events = ScheduleEngine.computeScheduledAlerts(
            data = data,
            startDate = now.toLocalDate(),
            days = 7,
            now = now
        )

        val registeredIds = mutableSetOf<String>()
        for (event in events) {
            val intent = Intent(context, PeriodAlertReceiver::class.java).apply {
                action = DeepLinkActions.BROADCAST_PERIOD_ALARM
                putExtra(DeepLinkActions.EXTRA_ALARM_ID, event.id)
                putExtra(DeepLinkActions.EXTRA_ALARM_TITLE, event.title)
                putExtra(DeepLinkActions.EXTRA_ALARM_BODY, event.body)
                putExtra(DeepLinkActions.EXTRA_ALARM_DATE_ISO, event.dateIso)
                event.periodIndex?.let { putExtra(DeepLinkActions.EXTRA_ALARM_PERIOD_INDEX, it) }
            }
            val pi = PendingIntent.getBroadcast(
                context,
                event.id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleSingleAlarm(alarmManager, event.triggerAtMillis, pi, useExact)
            registeredIds.add(event.id.toString())
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ALARM_IDS, registeredIds)
            .apply()

        scheduleNextBoundaryRefresh(context, data, now)
    }

    /**
     * Schedules ONLY the single next boundary refresh alarm (school start, next period, or school end)
     * with a +500ms offset past the minute edge so the receiver never fires milliseconds early.
     */
    fun scheduleNextBoundaryRefresh(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelBoundaryAlarm(context, alarmManager)

        val hasPinnedWidgets = PeriodWidgetUpdater.hasAnyWidgets(context)
        val boundaryMs = computeNextBoundaryWakeupMillis(
            data = data,
            now = now,
            hasPinnedWidgets = hasPinnedWidgets
        ) ?: return

        val nowMs = System.currentTimeMillis()
        val triggerMs = maxOf(boundaryMs + BOUNDARY_SAFETY_OFFSET_MS, nowMs + 1_500L)
        val useExact = canScheduleExactAlarms(context)
        val refreshIntent = Intent(context, PeriodAlertReceiver::class.java).apply {
            action = DeepLinkActions.BROADCAST_BOUNDARY_REFRESH
        }
        val refreshPi = PendingIntent.getBroadcast(
            context,
            BOUNDARY_REQUEST_CODE,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleSingleAlarm(alarmManager, triggerMs, refreshPi, useExact)
    }

    private fun scheduleSingleAlarm(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent,
        useExact: Boolean
    ) {
        try {
            if (useExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun cancelBoundaryAlarm(context: Context, alarmManager: AlarmManager) {
        val boundaryIntent = Intent(context, PeriodAlertReceiver::class.java).apply {
            action = DeepLinkActions.BROADCAST_BOUNDARY_REFRESH
        }
        val boundaryPi = PendingIntent.getBroadcast(
            context,
            BOUNDARY_REQUEST_CODE,
            boundaryIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (boundaryPi != null) {
            alarmManager.cancel(boundaryPi)
            boundaryPi.cancel()
        }
    }

    private fun cancelAllScheduledAlarms(context: Context, alarmManager: AlarmManager) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_ALARM_IDS, emptySet()).orEmpty()
        for (idStr in existing) {
            val id = idStr.toIntOrNull() ?: continue
            val intent = Intent(context, PeriodAlertReceiver::class.java).apply {
                action = DeepLinkActions.BROADCAST_PERIOD_ALARM
            }
            val pi = PendingIntent.getBroadcast(
                context,
                id,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
        cancelBoundaryAlarm(context, alarmManager)
    }

    fun ensureDailySafetyNetWorker(context: Context) {
        if (dailyWorkerEnsured) return
        val request = PeriodicWorkRequestBuilder<DailyRescheduleWorker>(1, TimeUnit.DAYS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
        dailyWorkerEnsured = true
    }
}
