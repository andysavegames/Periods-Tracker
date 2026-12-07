package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.example.DeskModeActivity
import com.example.MainActivity
import com.example.R
import com.example.alerts.DeepLinkActions
import com.example.data.TimetableRepository
import com.example.domain.HeroStyle
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime

object PeriodWidgetUpdater {

    private val COLOR_BUS_YELLOW = Color.parseColor("#F5C518")
    private val COLOR_MINT = Color.parseColor("#5EEAD4")

    fun hasAnyWidgets(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val smallIds = manager.getAppWidgetIds(ComponentName(context, PeriodWidgetSmallProvider::class.java))
        if (smallIds.isNotEmpty()) return true
        val mediumIds = manager.getAppWidgetIds(ComponentName(context, PeriodWidgetMediumProvider::class.java))
        return mediumIds.isNotEmpty()
    }

    fun updateAllWidgets(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val smallIds = manager.getAppWidgetIds(ComponentName(context, PeriodWidgetSmallProvider::class.java))
        if (smallIds.isNotEmpty()) {
            val views = buildSmallViews(context, data, now)
            smallIds.forEach { id -> manager.updateAppWidget(id, views) }
        }

        val mediumIds = manager.getAppWidgetIds(ComponentName(context, PeriodWidgetMediumProvider::class.java))
        if (mediumIds.isNotEmpty()) {
            val views = buildMediumViews(context, data, now)
            mediumIds.forEach { id -> manager.updateAppWidget(id, views) }
        }
    }

    private fun buildSmallViews(
        context: Context,
        data: AppData,
        now: LocalDateTime
    ): RemoteViews {
        val live = ScheduleEngine.evaluateLiveState(data, now)
        val views = RemoteViews(context.packageName, R.layout.widget_period_small)
        val isNavy = live.heroStyle == HeroStyle.NAVY_CLASS
        views.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (isNavy) R.drawable.widget_bg_navy else R.drawable.widget_bg_teal
        )
        val timerColor = if (isNavy) COLOR_BUS_YELLOW else COLOR_MINT
        views.setTextColor(R.id.widget_chronometer, timerColor)
        views.setTextColor(R.id.widget_static_status, timerColor)

        val nextShort = formatNextCompact(live.upNext)

        when (val phase = live.phase) {
            is LiveSchedulePhase.NoSchool -> {
                views.setTextViewText(R.id.widget_title, "No school today")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindStaticStatus(views, phase.reason ?: "Holiday")
                views.setTextViewText(R.id.widget_next_compact, phase.nextSchoolDay?.formattedSummary.orEmpty())
            }
            is LiveSchedulePhase.BeforeSchool -> {
                views.setTextViewText(R.id.widget_title, "School starts soon")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindChronometer(views, phase.targetMillis)
                views.setTextViewText(R.id.widget_next_compact, nextShort)
            }
            is LiveSchedulePhase.InSlot -> {
                if (phase.isActiveClass) {
                    views.setTextViewText(R.id.widget_title, phase.parsedPeriod?.subject ?: phase.slotDisplayName)
                    val cls = phase.parsedPeriod?.className
                    if (cls != null) {
                        views.setTextViewText(R.id.widget_class_chip, cls)
                        views.setViewVisibility(R.id.widget_class_chip, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                    }
                } else if (phase.parsedPeriod?.isFree == true) {
                    views.setTextViewText(R.id.widget_title, "Free period")
                    views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                } else {
                    views.setTextViewText(R.id.widget_title, phase.slotDisplayName)
                    views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                }
                bindChronometer(views, phase.targetMillis)
                views.setTextViewText(R.id.widget_next_compact, nextShort)
            }
            is LiveSchedulePhase.BetweenSlots -> {
                views.setTextViewText(R.id.widget_title, "Break")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindChronometer(views, phase.targetMillis)
                views.setTextViewText(R.id.widget_next_compact, nextShort)
            }
            is LiveSchedulePhase.SchoolOver -> {
                views.setTextViewText(R.id.widget_title, "School over")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindStaticStatus(views, "Done")
                views.setTextViewText(R.id.widget_next_compact, phase.nextSchoolDay?.formattedSummary.orEmpty())
            }
        }

        views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent(context, 7101, DeepLinkActions.ACTION_OPEN_NOW))
        return views
    }

    private fun buildMediumViews(
        context: Context,
        data: AppData,
        now: LocalDateTime
    ): RemoteViews {
        val live = ScheduleEngine.evaluateLiveState(data, now)
        val views = RemoteViews(context.packageName, R.layout.widget_period_medium)
        val isNavy = live.heroStyle == HeroStyle.NAVY_CLASS
        views.setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (isNavy) R.drawable.widget_bg_navy else R.drawable.widget_bg_teal
        )
        val timerColor = if (isNavy) COLOR_BUS_YELLOW else COLOR_MINT
        views.setTextColor(R.id.widget_chronometer, timerColor)
        views.setTextColor(R.id.widget_static_status, timerColor)

        val nextFull = formatNextMedium(live.upNext)

        when (val phase = live.phase) {
            is LiveSchedulePhase.NoSchool -> {
                views.setTextViewText(R.id.widget_slot_label, phase.reason ?: "No school")
                views.setTextViewText(R.id.widget_title, "No school today")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindStaticStatus(views, "Off")
                views.setTextViewText(R.id.widget_next_line, phase.nextSchoolDay?.formattedSummary ?: "No upcoming classes")
            }
            is LiveSchedulePhase.BeforeSchool -> {
                val startStr = ScheduleEngine.formatMinutesClock(phase.firstSlot.s, data.h24)
                views.setTextViewText(R.id.widget_slot_label, "Starts at $startStr")
                views.setTextViewText(R.id.widget_title, "School starts soon")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindChronometer(views, phase.targetMillis)
                views.setTextViewText(R.id.widget_next_line, nextFull)
            }
            is LiveSchedulePhase.InSlot -> {
                val range = "${ScheduleEngine.formatMinutesClock(phase.slot.s, data.h24)} – ${ScheduleEngine.formatMinutesClock(phase.slot.e, data.h24)}"
                views.setTextViewText(R.id.widget_slot_label, "${phase.slotDisplayName}  •  $range")
                if (phase.isActiveClass) {
                    views.setTextViewText(R.id.widget_title, phase.parsedPeriod?.subject ?: phase.slotDisplayName)
                    val cls = phase.parsedPeriod?.className
                    if (cls != null) {
                        views.setTextViewText(R.id.widget_class_chip, "Class $cls")
                        views.setViewVisibility(R.id.widget_class_chip, View.VISIBLE)
                    } else {
                        views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                    }
                } else if (phase.parsedPeriod?.isFree == true) {
                    views.setTextViewText(R.id.widget_title, "Free period")
                    views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                } else {
                    views.setTextViewText(R.id.widget_title, phase.slotDisplayName)
                    views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                }
                bindChronometer(views, phase.targetMillis)
                views.setTextViewText(R.id.widget_next_line, nextFull)
            }
            is LiveSchedulePhase.BetweenSlots -> {
                views.setTextViewText(R.id.widget_slot_label, "Between slots")
                views.setTextViewText(R.id.widget_title, "Break")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindChronometer(views, phase.targetMillis)
                views.setTextViewText(R.id.widget_next_line, nextFull)
            }
            is LiveSchedulePhase.SchoolOver -> {
                views.setTextViewText(R.id.widget_slot_label, ScheduleEngine.formatHeaderDate(now.toLocalDate()))
                views.setTextViewText(R.id.widget_title, "School over")
                views.setViewVisibility(R.id.widget_class_chip, View.GONE)
                bindStaticStatus(views, "Done")
                views.setTextViewText(R.id.widget_next_line, phase.nextSchoolDay?.formattedSummary ?: "See you next school day")
            }
        }

        // Tap actions: main card -> Now, quick pills -> Desk View, Note/Topic, Today's Day Schedule
        views.setOnClickPendingIntent(R.id.widget_root, openAppPendingIntent(context, 7201, DeepLinkActions.ACTION_OPEN_NOW))
        val deskIntent = Intent(context, DeskModeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val deskPending = PendingIntent.getActivity(
            context,
            7202,
            deskIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_action_desk, deskPending)
        views.setOnClickPendingIntent(R.id.widget_action_note, openAppPendingIntent(context, 7203, DeepLinkActions.ACTION_OPEN_NOTE_CURRENT))
        views.setOnClickPendingIntent(R.id.widget_action_day, openAppPendingIntent(context, 7204, DeepLinkActions.ACTION_OPEN_DAY_TODAY))

        return views
    }

    private fun bindChronometer(views: RemoteViews, targetEpochMillis: Long) {
        val remainingMs = (targetEpochMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val base = SystemClock.elapsedRealtime() + remainingMs
        views.setViewVisibility(R.id.widget_chronometer, View.VISIBLE)
        views.setViewVisibility(R.id.widget_static_status, View.GONE)
        views.setChronometer(R.id.widget_chronometer, base, null, true)
        views.setChronometerCountDown(R.id.widget_chronometer, true)
    }

    private fun bindStaticStatus(views: RemoteViews, status: String) {
        views.setViewVisibility(R.id.widget_chronometer, View.GONE)
        views.setViewVisibility(R.id.widget_static_status, View.VISIBLE)
        views.setTextViewText(R.id.widget_static_status, status)
    }

    private fun formatNextCompact(upNext: com.example.domain.UpNextInfo?): String {
        if (upNext == null) return ""
        val label = if (upNext.parsedPeriod != null && !upNext.parsedPeriod.isFree) {
            upNext.parsedPeriod.raw
        } else {
            upNext.slotDisplayName
        }
        return "Next: $label"
    }

    private fun formatNextMedium(upNext: com.example.domain.UpNextInfo?): String {
        if (upNext == null) return "Last slot of the day"
        val base = if (upNext.parsedPeriod != null && !upNext.parsedPeriod.isFree) {
            val cls = upNext.parsedPeriod.className?.let { "  →  Class $it" }.orEmpty()
            "Up next:  ${upNext.slotDisplayName}  •  ${upNext.parsedPeriod.subject}$cls  (${upNext.startTimeFormatted})"
        } else {
            "Up next:  ${upNext.slotDisplayName} at ${upNext.startTimeFormatted}"
        }
        return if (upNext.isNonClassSlot && upNext.nextClassAfterSlot != null) {
            val nc = upNext.nextClassAfterSlot
            val cls = nc.parsed.className?.let { "  →  Class $it" }.orEmpty()
            "$base  |  Class:  Per ${nc.periodShortLabel}  •  ${nc.parsed.subject}$cls"
        } else {
            base
        }
    }

    private fun openAppPendingIntent(context: Context, requestCode: Int, navAction: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, navAction)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class PeriodWidgetSmallProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val data = TimetableRepository(appContext).getSnapshot()
                PeriodWidgetUpdater.updateAllWidgets(appContext, data, LocalDateTime.now())
            } finally {
                pending.finish()
            }
        }
    }
}

class PeriodWidgetMediumProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val data = TimetableRepository(appContext).getSnapshot()
                PeriodWidgetUpdater.updateAllWidgets(appContext, data, LocalDateTime.now())
            } finally {
                pending.finish()
            }
        }
    }
}
