package com.example.domain

import com.example.model.AppData
import com.example.model.SyllabusChapter
import com.example.model.SyllabusSubjectTrack
import java.util.Locale
import java.util.UUID

data class DiscoveredSyllabusTrack(
    val trackKey: String,
    val grade: String,
    val subject: String,
    val sections: List<String>
)

data class SectionSyncProgress(
    val section: String,
    val completedCount: Int,
    val totalCount: Int,
    val fraction: Float
)

data class SyllabusTrackComparison(
    val track: SyllabusSubjectTrack,
    val sectionProgress: List<SectionSyncProgress>,
    val isInSync: Boolean,
    val aheadSection: String?,
    val behindSection: String?,
    val gapChapters: Int,
    val syncBadgeText: String,
    val catchUpSummary: String?
)

object SyllabusSyncEngine {

    private val GRADE_PREFIX_REGEX = Regex("^(\\d+)")

    fun normalizeGrade(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("Class ")
            .removePrefix("class ")
            .removePrefix("Grade ")
            .removePrefix("grade ")
            .trim()
            .uppercase(Locale.ROOT)
        return GRADE_PREFIX_REGEX.find(cleaned)?.groupValues?.getOrNull(1) ?: cleaned
    }

    fun normalizeSubject(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").uppercase(Locale.ROOT)

    fun normalizeSections(rawSections: List<String>): List<String> =
        rawSections
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedWith(compareBy<String>({ extractGradeNumeric(it) }, { it }))

    fun buildTrackKey(grade: String, subject: String): String =
        "${normalizeGrade(grade)}|${normalizeSubject(subject)}"

    fun extractGradeFromClassName(className: String): String {
        val norm = className.trim().uppercase(Locale.ROOT)
        return GRADE_PREFIX_REGEX.find(norm)?.groupValues?.getOrNull(1) ?: norm
    }

    private fun extractGradeNumeric(token: String): Int =
        GRADE_PREFIX_REGEX.find(token)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE

    /**
     * Scans the weekly timetable and active day overrides to discover Grade + Subject + Section groups
     * (e.g. Grade 5 • COMPUTER -> [5A, 5B]) so teachers can add syllabus tracks in one tap.
     */
    fun discoverTimetableTracks(appData: AppData): List<DiscoveredSyllabusTrack> {
        val grouped = linkedMapOf<String, MutableSet<String>>()
        val meta = mutableMapOf<String, Pair<String, String>>()

        val allEntries = buildList {
            appData.tt.values.forEach { addAll(it) }
            appData.ov.values.forEach { addAll(it.values) }
        }

        allEntries.forEach { raw ->
            val parsed = ScheduleEngine.parsePeriodText(raw)
            val cls = parsed.className ?: return@forEach
            if (parsed.isFree) return@forEach
            val grade = extractGradeFromClassName(cls)
            val subject = normalizeSubject(parsed.subject)
            if (grade.isEmpty() || subject.isEmpty()) return@forEach
            val key = buildTrackKey(grade, subject)
            meta[key] = grade to subject
            grouped.getOrPut(key) { linkedSetOf() }.add(cls.uppercase(Locale.ROOT))
        }

        return grouped.entries.map { (key, sectionsSet) ->
            val (grade, subject) = meta.getValue(key)
            DiscoveredSyllabusTrack(
                trackKey = key,
                grade = grade,
                subject = subject,
                sections = normalizeSections(sectionsSet.toList())
            )
        }.sortedWith(
            compareByDescending<DiscoveredSyllabusTrack> { it.sections.size > 1 }
                .thenBy { extractGradeNumeric(it.grade) }
                .thenBy { it.grade }
                .thenBy { it.subject }
        )
    }

    fun analyzeTrack(track: SyllabusSubjectTrack): SyllabusTrackComparison {
        val sections = normalizeSections(track.sections)
        val total = track.chapters.size
        val sectionProgress = sections.map { sec ->
            val done = track.chapters.count { ch ->
                ch.completedSections.any { it.equals(sec, ignoreCase = true) }
            }
            SectionSyncProgress(
                section = sec,
                completedCount = done,
                totalCount = total,
                fraction = if (total > 0) done.toFloat() / total.toFloat() else 0f
            )
        }

        if (total == 0) {
            return SyllabusTrackComparison(
                track = track,
                sectionProgress = sectionProgress,
                isInSync = true,
                aheadSection = null,
                behindSection = null,
                gapChapters = 0,
                syncBadgeText = "No chapters yet",
                catchUpSummary = null
            )
        }

        if (sectionProgress.size <= 1) {
            val only = sectionProgress.firstOrNull()
            return SyllabusTrackComparison(
                track = track,
                sectionProgress = sectionProgress,
                isInSync = true,
                aheadSection = null,
                behindSection = null,
                gapChapters = 0,
                syncBadgeText = if (only != null) "${only.completedCount}/$total completed" else "No sections",
                catchUpSummary = null
            )
        }

        val maxProgress = sectionProgress.maxBy { it.completedCount }
        val minProgress = sectionProgress.minBy { it.completedCount }
        val gap = (maxProgress.completedCount - minProgress.completedCount).coerceAtLeast(0)

        // Check whether every chapter has identical completion across all sections
        val mismatchedChapters = track.chapters.filter { ch ->
            val doneSet = sections.filter { sec ->
                ch.completedSections.any { it.equals(sec, ignoreCase = true) }
            }
            doneSet.isNotEmpty() && doneSet.size < sections.size
        }

        if (mismatchedChapters.isEmpty()) {
            val allDone = maxProgress.completedCount == total
            return SyllabusTrackComparison(
                track = track,
                sectionProgress = sectionProgress,
                isInSync = true,
                aheadSection = null,
                behindSection = null,
                gapChapters = 0,
                syncBadgeText = if (allDone) "All sections complete" else "In sync (${maxProgress.completedCount}/$total)",
                catchUpSummary = null
            )
        }

        val badgeText = if (gap > 0) {
            val unitWord = if (gap == 1) "chapter" else "chapters"
            "${minProgress.section} behind by $gap $unitWord"
        } else {
            "Different chapters covered"
        }

        // Build concise catch-up hint naming the first chapter the lagging section still needs
        val laggingNeeds = mismatchedChapters.firstOrNull { ch ->
            ch.completedSections.none { it.equals(minProgress.section, ignoreCase = true) }
        }
        val catchUpSummary = if (laggingNeeds != null) {
            "Catch up ${minProgress.section}: ${laggingNeeds.title}"
        } else {
            "Review ${mismatchedChapters.size} uneven chapter(s) across sections"
        }

        return SyllabusTrackComparison(
            track = track,
            sectionProgress = sectionProgress,
            isInSync = false,
            aheadSection = if (gap > 0) maxProgress.section else null,
            behindSection = if (gap > 0) minProgress.section else null,
            gapChapters = gap,
            syncBadgeText = badgeText,
            catchUpSummary = catchUpSummary
        )
    }

    fun upsertTrack(
        tracks: List<SyllabusSubjectTrack>,
        grade: String,
        subject: String,
        sections: List<String>
    ): List<SyllabusSubjectTrack> {
        val normGrade = normalizeGrade(grade)
        val normSubject = normalizeSubject(subject)
        val normSections = normalizeSections(sections)
        if (normGrade.isEmpty() || normSubject.isEmpty() || normSections.isEmpty()) return tracks

        val key = buildTrackKey(normGrade, normSubject)
        val existing = tracks.firstOrNull { it.trackKey.equals(key, ignoreCase = true) }
        val updatedTrack = if (existing != null) {
            val mergedSections = normalizeSections(existing.sections + normSections)
            existing.copy(
                grade = normGrade,
                subject = normSubject,
                sections = mergedSections
            )
        } else {
            SyllabusSubjectTrack(
                trackKey = key,
                grade = normGrade,
                subject = normSubject,
                sections = normSections,
                chapters = emptyList()
            )
        }

        val withoutExisting = tracks.filterNot { it.trackKey.equals(key, ignoreCase = true) }
        return (withoutExisting + updatedTrack).sortedWith(
            compareBy<SyllabusSubjectTrack>({ extractGradeNumeric(it.grade) }, { it.grade }, { it.subject })
        )
    }

    fun deleteTrack(
        tracks: List<SyllabusSubjectTrack>,
        trackKey: String
    ): List<SyllabusSubjectTrack> = tracks.filterNot { it.trackKey.equals(trackKey, ignoreCase = true) }

    fun addChaptersBulk(
        tracks: List<SyllabusSubjectTrack>,
        trackKey: String,
        rawTitles: List<String>
    ): List<SyllabusSubjectTrack> {
        val cleanTitles = rawTitles.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanTitles.isEmpty()) return tracks
        return tracks.map { track ->
            if (!track.trackKey.equals(trackKey, ignoreCase = true)) {
                track
            } else {
                val newChapters = cleanTitles.map { title ->
                    SyllabusChapter(
                        id = UUID.randomUUID().toString().take(12),
                        title = title,
                        completedSections = emptyList()
                    )
                }
                track.copy(chapters = track.chapters + newChapters)
            }
        }
    }

    fun toggleChapterSection(
        tracks: List<SyllabusSubjectTrack>,
        trackKey: String,
        chapterId: String,
        section: String
    ): List<SyllabusSubjectTrack> {
        val normSec = section.trim().uppercase(Locale.ROOT)
        if (normSec.isEmpty()) return tracks
        return tracks.map { track ->
            if (!track.trackKey.equals(trackKey, ignoreCase = true)) {
                track
            } else {
                val updatedChapters = track.chapters.map { ch ->
                    if (ch.id != chapterId) {
                        ch
                    } else {
                        val alreadyDone = ch.completedSections.any { it.equals(normSec, ignoreCase = true) }
                        val nextCompleted = if (alreadyDone) {
                            ch.completedSections.filterNot { it.equals(normSec, ignoreCase = true) }
                        } else {
                            normalizeSections(ch.completedSections + normSec)
                        }
                        ch.copy(completedSections = nextCompleted)
                    }
                }
                track.copy(chapters = updatedChapters)
            }
        }
    }

    fun deleteChapter(
        tracks: List<SyllabusSubjectTrack>,
        trackKey: String,
        chapterId: String
    ): List<SyllabusSubjectTrack> = tracks.map { track ->
        if (!track.trackKey.equals(trackKey, ignoreCase = true)) {
            track
        } else {
            track.copy(chapters = track.chapters.filterNot { it.id == chapterId })
        }
    }
}
