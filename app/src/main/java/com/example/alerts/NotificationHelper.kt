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
import com.example.domain.ApkUpdateDownloader
import com.example.domain.LiveSchedulePhase
import com.example.domain.ScheduleEngine
import com.example.model.AppData
import java.time.LocalDateTime

object NotificationHelper {

    const val CHANNEL_ALERTS_SOUND = "period_alerts_sound"
    const val CHANNEL_ALERTS_VIBRATE = "period_alerts_vibrate"
    const val CHANNEL_ONGOING_STATUS = "period_live_status"
    const val CHANNEL_UPDATE_DOWNLOAD = "period_update_download"

    const val ONGOING_NOTIFICATION_ID = 4001
    const val UPDATE_DOWNLOAD_NOTIFICATION_ID = 4002

    private val VIBRATION_PATTERN = longArrayOf(0L, 280L, 140L, 280L)

    @Volatile
    private var channelsInitialized = false

    fun ensureChannels(context: Context) {
        if (channelsInitialized) return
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

        val updateDownloadChannel = NotificationChannel(
            CHANNEL_UPDATE_DOWNLOAD,
            context.getString(R.string.channel_update_download_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_update_download_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannel(soundChannel)
        manager.createNotificationChannel(vibrateChannel)
        manager.createNotificationChannel(ongoingChannel)
        manager.createNotificationChannel(updateDownloadChannel)
        channelsInitialized = true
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

    data class OngoingNotificationContent(
        val title: String,
        val subtitle: String,
        val inboxLines: List<String>,
        val chronometerTargetMs: Long?,
        val summaryText: String?,
        val isMutedToday: Boolean
    )

    /**
     * Builds the collapsed and expanded content for the live ongoing notification.
     * Kept pure so JVM unit tests can assert that the current class is shown only once
     * (in the header) while expanded inbox lines display the time window, notes/topics, and Up Next.
     */
    fun buildOngoingNotificationContent(
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ): OngoingNotificationContent {
        val live = ScheduleEngine.evaluateLiveState(data, now)
        val mutedTag = if (live.isMutedToday) " (Muted)" else ""

        val title: String
        val subtitle: String
        val inboxLines = mutableListOf<String>()
        var chronometerTargetMs: Long? = null

        val upNext = live.upNext
        val upNextCompactLine: String? = upNext?.let { next ->
            val nextBadge = ScheduleEngine.periodCodeBadge(next.slot)
            if (!next.isNonClassSlot && next.parsedPeriod != null) {
                val cls = next.parsedPeriod.className?.let { "  →  Class $it" }.orEmpty()
                "NEXT:  $nextBadge  •  ${next.parsedPeriod.subject}$cls  (${next.startTimeFormatted})"
            } else {
                val breakText = if (next.parsedPeriod?.isFree == true) "Free ($nextBadge)" else next.slotDisplayName
                val nc = next.nextClassAfterSlot
                if (nc != null) {
                    val cls = nc.parsed.className?.let { "  →  Class $it" }.orEmpty()
                    val ncBadge = ScheduleEngine.periodCodeBadge(nc.slot)
                    "NEXT:  $breakText (${next.startTimeFormatted})  •  $ncBadge  •  ${nc.parsed.subject}$cls  (${nc.startTimeFormatted})"
                } else {
                    "NEXT:  $breakText at ${next.startTimeFormatted}"
                }
            }
        }

        when (val phase = live.phase) {
            is LiveSchedulePhase.NoSchool -> {
                title = "No school today$mutedTag"
                subtitle = phase.nextSchoolDay?.formattedSummary ?: "Enjoy your day off"
                inboxLines.add("Status:  ${phase.reason ?: "Holiday"}")
                phase.nextSchoolDay?.let { inboxLines.add("Next school day:  ${it.formattedSummary}") }
            }
            is LiveSchedulePhase.BeforeSchool -> {
                title = "School starts soon$mutedTag"
                subtitle = upNextCompactLine ?: "First up: ${phase.firstSlotLabel} at ${ScheduleEngine.formatMinutesClock(phase.firstSlot.s, data.h24)}"
                chronometerTargetMs = phase.targetMillis
                inboxLines.add("Starts at:  ${ScheduleEngine.formatMinutesClock(phase.firstSlot.s, data.h24)}")
            }
            is LiveSchedulePhase.InSlot -> {
                chronometerTargetMs = phase.targetMillis
                val range = "${ScheduleEngine.formatMinutesClock(phase.slot.s, data.h24)} – ${ScheduleEngine.formatMinutesClock(phase.slot.e, data.h24)}"
                val periodCode = ScheduleEngine.periodCodeBadge(phase.slot)
                title = if (phase.isActiveClass) {
                    val cls = phase.parsedPeriod?.className?.let { "  →  Class $it" }.orEmpty()
                    "NOW:  $periodCode  •  ${phase.parsedPeriod?.subject ?: phase.slotDisplayName}$cls$mutedTag"
                } else if (phase.parsedPeriod?.isFree == true) {
                    "NOW:  Free period ($periodCode)$mutedTag"
                } else {
                    "NOW:  ${phase.slotDisplayName}$mutedTag"
                }

                subtitle = upNextCompactLine ?: "Last slot of the day  •  Ends ${ScheduleEngine.formatMinutesClock(phase.slot.e, data.h24)}"

                // Header (BigContentTitle) already displays the active period & class once;
                // show only the period time window, optional reminder/topic (deduplicated), and Up Next below.
                inboxLines.add("Time:  $range")
                phase.note?.let { inboxLines.add("Note:  $it") }
                phase.lastTopic?.let { topic ->
                    val alreadyShownAsNote = phase.note?.trim().equals(topic.t.trim(), ignoreCase = true)
                    if (!alreadyShownAsNote) {
                        inboxLines.add("Last topic:  ${topic.t} (${topic.d})")
                    }
                }
            }
            is LiveSchedulePhase.BetweenSlots -> {
                chronometerTargetMs = phase.targetMillis
                title = "NOW:  Break$mutedTag"
                subtitle = upNextCompactLine ?: "Next: ${ScheduleEngine.slotDisplayName(phase.nextSlot)}"
                inboxLines.add("Break until  ${ScheduleEngine.formatMinutesClock(phase.nextSlot.s, data.h24)}")
            }
            is LiveSchedulePhase.SchoolOver -> {
                title = "School over$mutedTag"
                subtitle = phase.nextSchoolDay?.formattedSummary ?: "Done for the day"
                phase.nextSchoolDay?.let { inboxLines.add("Next school day:  ${it.formattedSummary}") }
            }
        }

        // Add structured Up Next & Next Class lines for expanded lock-screen view
        upNext?.let { next ->
            val nextBadge = ScheduleEngine.periodCodeBadge(next.slot)
            if (!next.isNonClassSlot && next.parsedPeriod != null) {
                val cls = next.parsedPeriod.className?.let { "  →  Class $it" }.orEmpty()
                inboxLines.add("Up Next:  $nextBadge  •  ${next.parsedPeriod.subject}$cls  at ${next.startTimeFormatted}")
            } else {
                val breakName = if (next.parsedPeriod?.isFree == true) "$nextBadge (Free)" else next.slotDisplayName
                inboxLines.add("Up Next:  $breakName at ${next.startTimeFormatted}")
                next.nextClassAfterSlot?.let { nc ->
                    val cls = nc.parsed.className?.let { "  →  Class $it" }.orEmpty()
                    val ncBadge = ScheduleEngine.periodCodeBadge(nc.slot)
                    inboxLines.add("Next Class:  $ncBadge  •  ${nc.parsed.subject}$cls  at ${nc.startTimeFormatted}")
                }
            }
        }

        val activeSchedule = ScheduleEngine.effectiveScheduleNameForDate(data, now.toLocalDate())
        return OngoingNotificationContent(
            title = title,
            subtitle = subtitle,
            inboxLines = inboxLines,
            chronometerTargetMs = chronometerTargetMs,
            summaryText = activeSchedule,
            isMutedToday = live.isMutedToday
        )
    }

    /**
     * Computes a safe Android notification timeout (ms) matching the remaining countdown window
     * so the system automatically clears the expiring chronometer at 00:00 instead of ever
     * counting into negative values (-0:00, -0:01, -0:02) if a broadcast is momentarily delayed.
     */
    fun computeChronometerTimeoutMillis(targetMs: Long?, nowMs: Long): Long? {
        if (targetMs == null || targetMs <= nowMs) return null
        return (targetMs - nowMs).coerceAtLeast(1_000L)
    }

    /**
     * Determines whether the live ongoing notification should currently be visible.
     * When [AppData.ongoingSchoolHoursOnly] is enabled (default), the notification appears
     * automatically at school start and disappears automatically when school is over,
     * as well as on Sundays and holidays.
     */
    fun shouldShowOngoingNotification(
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ): Boolean {
        if (!data.ongoing) return false
        if (!data.ongoingSchoolHoursOnly) return true
        val live = ScheduleEngine.evaluateLiveState(data, now)
        return ScheduleEngine.isWithinSchoolHours(live)
    }

    fun updateOngoingNotification(
        context: Context,
        data: AppData,
        now: LocalDateTime = LocalDateTime.now()
    ) {
        val manager = NotificationManagerCompat.from(context)
        if (!hasNotificationPermission(context) || !shouldShowOngoingNotification(data, now)) {
            manager.cancel(ONGOING_NOTIFICATION_ID)
            return
        }
        ensureChannels(context)

        val content = buildOngoingNotificationContent(data, now)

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
        val muteLabel = if (content.isMutedToday) "Unmute today" else "Mute today"

        val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(content.title)
        content.inboxLines.forEach { line -> inboxStyle.addLine(line) }
        if (content.summaryText != null) {
            inboxStyle.setSummaryText(content.summaryText)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_STATUS)
            .setSmallIcon(R.drawable.ic_bell_notification)
            .setContentTitle(content.title)
            .setContentText(content.subtitle)
            .setStyle(inboxStyle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openDayPending)
            .addAction(0, "Desk View", deskPending)
            .addAction(0, "Note / Topic", notePending)
            .addAction(0, muteLabel, mutePending)

        val nowMs = System.currentTimeMillis()
        val targetMs = content.chronometerTargetMs
        val timeoutMs = computeChronometerTimeoutMillis(targetMs, nowMs)
        if (targetMs != null && timeoutMs != null) {
            builder
                .setWhen(targetMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setTimeoutAfter(timeoutMs)
        } else {
            builder
                .setShowWhen(false)
                .setUsesChronometer(false)
        }

        manager.notify(ONGOING_NOTIFICATION_ID, builder.build())
    }

    /**
     * Posts or updates a silent Android notification-bar progress bar while an in-app APK
     * download is minimized. Tapping expands the in-app dialog; Cancel stops the download.
     */
    fun showUpdateDownloadProgress(
        context: Context,
        tagName: String,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val expandIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_EXPAND_UPDATE_DOWNLOAD)
        }
        val expandPending = PendingIntent.getActivity(
            context,
            5101,
            expandIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_CANCEL_UPDATE_DOWNLOAD)
        }
        val cancelPending = PendingIntent.getActivity(
            context,
            5102,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val indeterminate = totalBytes <= 0L
        val percent = if (!indeterminate) {
            ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val subtitle = if (!indeterminate) {
            "${ApkUpdateDownloader.formatByteSize(downloadedBytes)} / ${ApkUpdateDownloader.formatByteSize(totalBytes)}  •  $percent%"
        } else {
            "${ApkUpdateDownloader.formatByteSize(downloadedBytes)} downloaded  •  $fileName"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATE_DOWNLOAD)
            .setSmallIcon(R.drawable.ic_bell_notification)
            .setContentTitle("Downloading Period Timer $tagName")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, percent, indeterminate)
            .setContentIntent(expandPending)
            .addAction(0, "Expand", expandPending)
            .addAction(0, "Cancel", cancelPending)
            .build()

        NotificationManagerCompat.from(context).notify(UPDATE_DOWNLOAD_NOTIFICATION_ID, notification)
    }

    /**
     * Replaces the minimized progress notification with a completed "Update ready" notification
     * featuring a direct Install action.
     */
    fun showUpdateDownloadCompleted(
        context: Context,
        tagName: String,
        fileName: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val expandIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_EXPAND_UPDATE_DOWNLOAD)
        }
        val expandPending = PendingIntent.getActivity(
            context,
            5103,
            expandIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val installIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DeepLinkActions.EXTRA_NAV_ACTION, DeepLinkActions.ACTION_INSTALL_UPDATE_APK)
        }
        val installPending = PendingIntent.getActivity(
            context,
            5104,
            installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATE_DOWNLOAD)
            .setSmallIcon(R.drawable.ic_bell_notification)
            .setContentTitle("Period Timer $tagName ready to install")
            .setContentText("$fileName downloaded — tap Install to update directly.")
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(installPending)
            .addAction(0, "Install", installPending)
            .addAction(0, "View", expandPending)
            .build()

        NotificationManagerCompat.from(context).notify(UPDATE_DOWNLOAD_NOTIFICATION_ID, notification)
    }

    fun cancelUpdateDownloadNotification(context: Context) {
        NotificationManagerCompat.from(context).cancel(UPDATE_DOWNLOAD_NOTIFICATION_ID)
    }
}
