package com.example.domain

import com.example.model.AppData
import java.security.MessageDigest
import java.time.LocalDate

/**
 * Pure deterministic fingerprint covering every field that affects scheduled bell alarms.
 * Allows AlertScheduler to skip expensive 7-day AlarmManager cancel/re-schedule IPC storms
 * on warm/cold launches when nothing in the schedule, alerts, date, or permissions changed.
 */
object AlarmSyncFingerprint {

    fun compute(
        data: AppData,
        today: LocalDate,
        canScheduleExactAlarms: Boolean
    ): String {
        val sb = StringBuilder(512)
        sb.append("v1|")
        sb.append(today.toString()).append('|')
        sb.append(canScheduleExactAlarms).append('|')
        sb.append(data.notif).append('|')
        sb.append(data.lead).append('|')
        sb.append(data.snd).append('|')
        sb.append(data.voiceAnnounce).append('|')
        sb.append(data.chimeStyle).append('|')
        sb.append(data.customChimeUri).append('|')
        sb.append(data.mutedDate.orEmpty()).append('|')
        sb.append(data.h24).append('|')
        sb.append(data.ongoing).append('|')
        sb.append(data.ongoingSchoolHoursOnly).append('|')
        sb.append(data.activeProfile.orEmpty()).append('|')

        // Default bell slots
        data.bells.forEach { b ->
            sb.append(b.n).append(':').append(b.s).append('-').append(b.e).append(':').append(b.t).append(':').append(b.k).append(';')
        }
        sb.append('|')

        // Named bell profiles (sorted for determinism)
        data.prof.keys.sorted().forEach { name ->
            sb.append(name).append('=')
            data.prof[name].orEmpty().forEach { b ->
                sb.append(b.n).append(':').append(b.s).append('-').append(b.e).append(':').append(b.t).append(':').append(b.k).append(',')
            }
            sb.append(';')
        }
        sb.append('|')

        // Per-date bell overrides
        data.sched.keys.sorted().forEach { iso ->
            sb.append(iso).append('=').append(data.sched[iso]).append(';')
        }
        sb.append('|')

        // Weekly timetable
        data.tt.keys.sorted().forEach { day ->
            sb.append(day).append('=').append(data.tt[day].orEmpty().joinToString(",")).append(';')
        }
        sb.append('|')

        // One-day timetable overrides
        data.ov.keys.sorted().forEach { iso ->
            sb.append(iso).append('=')
            val dayOv = data.ov[iso].orEmpty()
            dayOv.keys.sorted().forEach { k ->
                sb.append(k).append(':').append(dayOv[k]).append(',')
            }
            sb.append(';')
        }
        sb.append('|')

        // Holidays & no-school dates
        data.hr.forEach { h ->
            sb.append(h.n).append(':').append(h.a).append('-').append(h.b).append(';')
        }
        sb.append('|')
        data.hol.keys.sorted().forEach { iso ->
            if (data.hol[iso] == true) sb.append(iso).append(';')
        }

        val digest = MessageDigest.getInstance("SHA-256").digest(sb.toString().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun shouldRescheduleAlarms(
        previousFingerprint: String?,
        currentFingerprint: String,
        force: Boolean = false
    ): Boolean {
        if (force) return true
        return previousFingerprint.isNullOrBlank() || previousFingerprint != currentFingerprint
    }
}
