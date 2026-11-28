package com.example.alerts

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.DeskModeActivity
import com.example.MainActivity
import com.example.R
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import java.time.LocalDateTime

object NotificationHelper {

    const val CHANNEL_ALERTS_SOUND = "period_alerts_sound"
    const val CHANNEL_ALERTS_VIBRATE = "period_alerts_vibrate"
    const val CHANNEL_ONGOING_STATUS = "period_live_status"

    const val ONGOING_NOTIFICATION_ID = 4001

    private val VIBRATION_PATTERN = longArrayOf(0L, 280L, 140L, 280L)

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val soundChannel = NotificationChannel(
            CHANNEL_ALERTS_SOUND,
            context.getString(R.string.channel_alerts_sound_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alerts_sound_desc)
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            setSound(soundUri, audioAttrs)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val vibrateChannel = NotificationChannel(
            CHANNEL_ALERTS_VIBRATE,
            context.getString(R.string.channel_alerts_vibrate_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alerts_vibrate_desc)
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val ongoingChannel = NotificationChannel(
            CHANNEL_ONGOING_STATUS,
            context.getString(R.string.channel_ongoing_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_ongoing_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(soundChannel)
        manager.createNotificationChannel(vibrateChannel)
        manager.createNotificationChannel(ongoingChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showPeriodAlert(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        withSound: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val channelId = if (withSound) CHANNEL_ALERTS_SOUND else CHANNEL_ALERTS_VIBRATE
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_OPEN_NOW)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_bell_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
    }

    fun updateOngoingNotification(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ) {
        val manager = NotificationManagerCompat.from(context)
        if (!data.ongoing || !hasNotificationPermission(context)) {
            manager.cancel(ONGOING_NOTIFICATION_ID)
            return
        }
        ensureChannels(context)

        val live = ScheduleEngine.evaluateLiveState(data, now)
        val mutedTag = if (live.isMutedToday) " • Muted today" else ""

        val title: String
        val subtitle: String
        var chronometerTargetMs: Long? = null

        when (val phase = live.phase) {
            is LiveSchedulePhase.NoSchool -> {
                title = "No school today$mutedTag"
                subtitle = phase.nextSchoolDay?.formattedSummary ?: "Enjoy your day off"
            }
            is LiveSchedulePhase.BeforeSchool -> {
                title = "School starts soon$mutedTag"
                val firstText = phase.firstSlotParsed?.takeIf { !it.isFree }?.raw ?: phase.firstSlotLabel
                subtitle = "First up: $firstText at ${ScheduleEngine.formatMinutesClock(phase.firstSlot.s, data.h24)}"
                chronometerTargetMs = phase.targetMillis
            }
            is LiveSchedulePhase.InSlot -> {
                chronometerTargetMs = phase.targetMillis
                title = if (phase.isActiveClass) {
                    val cls = phase.parsedPeriod?.className?.let { " • Class $it" }.orEmpty()
                    "${phase.parsedPeriod?.subject ?: phase.slotDisplayName}$cls$mutedTag"
                } else if (phase.parsedPeriod?.isFree == true) {
                    "Free period (${phase.slotDisplayName})$mutedTag"
                } else {
                    "${phase.slotDisplayName}$mutedTag"
                }
                val parts = mutableListOf<String>()
                live.upNext?.let { next ->
                    val nextDesc = if (next.parsedPeriod != null && !next.parsedPeriod.isFree) {
                        next.parsedPeriod.raw
                    } else {
                        next.slotDisplayName
                    }
                    parts.add("Next: $nextDesc (${next.startTimeFormatted})")
                    if (next.isNonClassSlot && next.nextClassAfterSlot != null) {
                        parts.add("Next class: ${next.nextClassAfterSlot.parsed.raw} (${next.nextClassAfterSlot.startTimeFormatted})")
                    }
                }
                phase.note?.let { parts.add("Note: $it") }
                subtitle = parts.joinToString(" • ").ifEmpty {
                    "${ScheduleEngine.formatMinutesClock(phase.slot.s, data.h24)} – ${ScheduleEngine.formatMinutesClock(phase.slot.e, data.h24)}"
                }
            }
            is LiveSchedulePhase.BetweenSlots -> {
                chronometerTargetMs = phase.targetMillis
                title = "Break$mutedTag"
                subtitle = "Next: ${ScheduleEngine.slotDisplayName(phase.nextSlot)} at ${ScheduleEngine.formatMinutesClock(phase.nextSlot.s, data.h24)}"
            }
            is LiveSchedulePhase.SchoolOver -> {
                title = "School over$mutedTag"
                subtitle = phase.nextSchoolDay?.formattedSummary ?: "Done for the day"
            }
        }

        // Tapping notification body jumps directly to today's Day schedule
        val openDayIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_OPEN_DAY_TODAY)
        }
        val openDayPending = PendingIntent.getActivity(
            context,
            5001,
            openDayIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Quick Action 1: Desk View (opens full-screen countdown over lock screen)
        val deskIntent = Intent(context, DeskModeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val deskPending = PendingIntent.getActivity(
            context,
            5002,
            deskIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Quick Action 2: Add Note / Topic for current class
        val noteIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_OPEN_NOTE_CURRENT)
        }
        val notePending = PendingIntent.getActivity(
            context,
            5003,
            noteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Quick Action 3: Mute / Unmute today's alerts (works directly without unlocking)
        val muteIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = DeepLinkActions.BROADCAST_TOGGLE_MUTE_TODAY
        }
        val mutePending = PendingIntent.getBroadcast(
            context,
            5004,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteLabel = if (live.isMutedToday) "Unmute today" else "Mute today"

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_STATUS)
            .setSmallIcon(R.drawable.ic_bell_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openDayPending)
            .addAction(0, "Desk View", deskPending)
            .addAction(0, "Note / Topic", notePending)
            .addAction(0, muteLabel, mutePending)

        if (chronometerTargetMs != null && chronometerTargetMs > System.currentTimeMillis()) {
            builder
                .setWhen(chronometerTargetMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            builder
                .setShowWhen(false)
                .setUsesChronometer(false)
        }

        manager.notify(ONGOING_NOTIFICATION_ID, builder.build())
    }
}
