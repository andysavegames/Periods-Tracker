package com.example.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.domain.AlarmSyncFingerprint
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.domain.ScheduledAlertEvent
import com.example.model.AppData
import com.example.widget.PeriodWidgetUpdater
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object AlertScheduler {

    private const val PREFS_NAME = "period_timer_alarm_registry"
    private const val KEY_ALARM_IDS = "scheduled_alarm_ids"
    private const val KEY_SYNC_FINGERPRINT = "scheduled_alarm_fingerprint_v1"
    private const val BOUNDARY_REQUEST_CODE = 990_001
    private const val ALARM_CLOCK_SHOW_REQUEST_CODE = 990_002
    private const val DAILY_WORK_NAME = "period_timer_daily_reschedule"
    private const val BOUNDARY_SAFETY_OFFSET_MS = 150L
    private const val PRE_SCHOOL_ALARM_CLOCK_WINDOW_SEC = 15 * 60L
    private const val MAX_ALARM_CLOCK_HORIZON_MS = 2 * 60 * 60 * 1000L // 2 hours max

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
     * Returns true when [triggerEpochMillis] is an imminent school-hours alarm (currently inside
     * school hours, or within 15 minutes before the first bell on a school day, and same calendar
     * day within 2 hours). Only these triggers use [AlarmManager.setAlarmClock] so Android Doze
     * cannot delay 5-minute warnings or period-end rollovers, while overnight/holiday periods
     * stay completely free of alarm-clock icons and wakeups.
     */
    fun shouldUseAlarmClockForTrigger(
        data: AppData,
        now: LocalDateTime,
        triggerEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        val deltaMs = triggerEpochMillis - nowMs
        if (deltaMs <= 0L || deltaMs > MAX_ALARM_CLOCK_HORIZON_MS) return false

        val triggerDate = Instant.ofEpochMilli(triggerEpochMillis).atZone(zone).toLocalDate()
        if (triggerDate != now.toLocalDate()) return false

        val live = ScheduleEngine.evaluateLiveState(data, now, zone)
        return when (val phase = live.phase) {
            is LiveSchedulePhase.InSlot,
            is LiveSchedulePhase.BetweenSlots -> true
            is LiveSchedulePhase.BeforeSchool -> phase.remainingSeconds <= PRE_SCHOOL_ALARM_CLOCK_WINDOW_SEC
            is LiveSchedulePhase.SchoolOver,
            is LiveSchedulePhase.NoSchool -> false
        }
    }

    /**
     * Picks the single earliest upcoming [ScheduledAlertEvent] that qualifies for Doze-exempt
     * [AlarmManager.setAlarmClock] scheduling right now (for example, an upcoming 5-minute
     * pre-end warning ahead of the next period-end slot start).
     */
    fun selectNextPrioritySchoolAlert(
        data: AppData,
        events: List<ScheduledAlertEvent>,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault()
    ): ScheduledAlertEvent? {
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        val earliest = events.firstOrNull { it.triggerAtMillis > nowMs } ?: return null
        return earliest.takeIf { shouldUseAlarmClockForTrigger(data, now, it.triggerAtMillis, zone) }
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
            // Lightweight update: promote ONLY the single next imminent school-hours alert + boundary
            // to Doze-exempt AlarmClock without rebuilding all ~100 7-day alarms
            promoteNextImminentSchoolAlarm(context, data, now)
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
        val priorityAlertId = if (useExact) {
            selectNextPrioritySchoolAlert(data, events, now)?.id
        } else {
            null
        }

        val registeredIds = mutableSetOf<String>()
        for (event in events) {
            val pi = buildPeriodAlarmPendingIntent(context, event)
            val useAlarmClock = useExact && event.id == priorityAlertId
            scheduleSingleAlarm(
                context = context,
                alarmManager = alarmManager,
                triggerAtMillis = event.triggerAtMillis,
                pendingIntent = pi,
                useExact = useExact,
                useAlarmClock = useAlarmClock
            )
            registeredIds.add(event.id.toString())
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_ALARM_IDS, registeredIds)
            .apply()

        scheduleNextBoundaryRefresh(context, data, now, precomputedEvents = events)
    }

    /**
     * Promotes the single next upcoming school-hours alert (e.g., 5-minute pre-end warning or
     * next period start) to [AlarmManager.setAlarmClock] after the previous alarm fires,
     * keeping background IPC minimal while preventing Android Doze from delaying warnings.
     */
    private fun promoteNextImminentSchoolAlarm(
        context: Context,
        data: AppData,
        now: LocalDateTime
    ) {
        val useExact = canScheduleExactAlarms(context)
        if (!useExact || !data.notif) return
        val todayEvents = ScheduleEngine.computeScheduledAlerts(
            data = data,
            startDate = now.toLocalDate(),
            days = 1,
            now = now
        )
        val nextAlert = selectNextPrioritySchoolAlert(data, todayEvents, now) ?: return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPeriodAlarmPendingIntent(context, nextAlert)
        scheduleSingleAlarm(
            context = context,
            alarmManager = alarmManager,
            triggerAtMillis = nextAlert.triggerAtMillis,
            pendingIntent = pi,
            useExact = true,
            useAlarmClock = true
        )
    }

    /**
     * Schedules ONLY the single next boundary refresh alarm (school start, next period, or school end)
     * with a +150ms offset past the minute edge so the receiver never fires milliseconds early.
     * Uses Doze-exempt [AlarmManager.setAlarmClock] during active school hours when no earlier
     * priority bell alert is already armed, preventing negative (-0:01, -0:02) countdowns.
     */
    fun scheduleNextBoundaryRefresh(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now(),
        precomputedEvents: List<ScheduledAlertEvent>? = null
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
        val triggerMs = maxOf(boundaryMs + BOUNDARY_SAFETY_OFFSET_MS, nowMs + 1_000L)
        val useExact = canScheduleExactAlarms(context)

        // Check if an imminent bell/warning alert is scheduled strictly BEFORE this boundary
        // (e.g., 5-min warning at 09:05 when boundary is 09:10). If so, the warning gets AlarmClock
        // first, and once it fires at 09:05, this boundary at 09:10 is promoted to AlarmClock!
        val events = precomputedEvents ?: if (data.notif) {
            ScheduleEngine.computeScheduledAlerts(data, now.toLocalDate(), days = 1, now = now)
        } else {
            emptyList()
        }
        val nextPriorityAlert = selectNextPrioritySchoolAlert(data, events, now)
        val hasEarlierPriorityAlert = nextPriorityAlert != null &&
            nextPriorityAlert.triggerAtMillis < boundaryMs - 1_000L

        val useAlarmClockForBoundary = useExact &&
            !hasEarlierPriorityAlert &&
            shouldUseAlarmClockForTrigger(data, now, boundaryMs)

        val refreshIntent = Intent(context, PeriodAlertReceiver::class.java).apply {
            action = DeepLinkActions.BROADCAST_BOUNDARY_REFRESH
        }
        val refreshPi = PendingIntent.getBroadcast(
            context,
            BOUNDARY_REQUEST_CODE,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleSingleAlarm(
            context = context,
            alarmManager = alarmManager,
            triggerAtMillis = triggerMs,
            pendingIntent = refreshPi,
            useExact = useExact,
            useAlarmClock = useAlarmClockForBoundary
        )
    }

    private fun buildPeriodAlarmPendingIntent(
        context: Context,
        event: ScheduledAlertEvent
    ): PendingIntent {
        val intent = Intent(context, PeriodAlertReceiver::class.java).apply {
            action = DeepLinkActions.BROADCAST_PERIOD_ALARM
            putExtra(DeepLinkActions.EXTRA_ALARM_ID, event.id)
            putExtra(DeepLinkActions.EXTRA_ALARM_TITLE, event.title)
            putExtra(DeepLinkActions.EXTRA_ALARM_BODY, event.body)
            putExtra(DeepLinkActions.EXTRA_ALARM_DATE_ISO, event.dateIso)
            event.periodIndex?.let { putExtra(DeepLinkActions.EXTRA_ALARM_PERIOD_INDEX, it) }
        }
        return PendingIntent.getBroadcast(
            context,
            event.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowAppPendingIntent(context: Context): PendingIntent {
        val showIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_OPEN_NOW)
        }
        return PendingIntent.getActivity(
            context,
            ALARM_CLOCK_SHOW_REQUEST_CODE,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleSingleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent,
        useExact: Boolean,
        useAlarmClock: Boolean
    ) {
        try {
            if (useAlarmClock && useExact) {
                val info = AlarmManager.AlarmClockInfo(
                    triggerAtMillis,
                    buildShowAppPendingIntent(context)
                )
                alarmManager.setAlarmClock(info, pendingIntent)
            } else if (useExact) {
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
