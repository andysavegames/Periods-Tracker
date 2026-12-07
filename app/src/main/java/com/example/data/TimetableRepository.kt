package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.BackupModule
import com.example.domain.ModularBackupArchiver
import com.example.domain.NotesImportMode
import com.example.domain.OnboardingValidator
import com.example.domain.ParsedBackupArchive
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImportResult
import com.example.domain.SyllabusSyncEngine
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import com.example.model.HolidayRange
import com.example.model.TopicEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.time.LocalDate

private val Context.periodTimerDataStore: DataStore<Preferences> by preferencesDataStore(name = "period_timer_prefs")

class TimetableRepository(private val context: Context) {

    private val adapter get() = SharedMoshi.appDataAdapter

    val appDataFlow: Flow<AppData> = context.periodTimerDataStore.data.map { prefs ->
        val raw = prefs[KEY_APP_DATA]
        val base = if (raw.isNullOrBlank()) {
            DefaultSeedData.createDefaultAppData()
        } else {
            runCatching { adapter.fromJson(raw) }.getOrNull()
                ?: DefaultSeedData.createDefaultAppData()
        }
        val winterSeeded = prefs[KEY_WINTER_PRESET_SEEDED] == true
        if (!winterSeeded && !base.prof.containsKey(DefaultSeedData.WINTER_PRESET_NAME)) {
            base.copy(prof = base.prof + (DefaultSeedData.WINTER_PRESET_NAME to DefaultSeedData.winterBells()))
        } else {
            base
        }
    }.flowOn(Dispatchers.IO)

    suspend fun getSnapshot(): AppData = appDataFlow.first()

    /**
     * Resolves whether the v2 first-launch setup wizard should be shown on startup.
     * Must run BEFORE [ensureDefaultPresetsMigrated] writes [KEY_APP_DATA] so fresh installs
     * are accurately distinguished from v1 upgrades.
     */
    suspend fun resolveShouldShowOnboardingOnLaunch(): Boolean {
        var shouldShow = false
        context.periodTimerDataStore.edit { prefs ->
            val savedCompleted = prefs[KEY_ONBOARDING_COMPLETED]
            val hasExistingData = !prefs[KEY_APP_DATA].isNullOrBlank()
            shouldShow = OnboardingValidator.shouldShowOnStartup(savedCompleted, hasExistingData)
            if (savedCompleted == null) {
                prefs[KEY_ONBOARDING_COMPLETED] = !shouldShow
            }
        }
        return shouldShow
    }

    suspend fun markOnboardingCompleted() {
        context.periodTimerDataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = true
        }
    }

    suspend fun ensureDefaultPresetsMigrated() {
        context.periodTimerDataStore.edit { prefs ->
            if (prefs[KEY_WINTER_PRESET_SEEDED] == true) return@edit
            val raw = prefs[KEY_APP_DATA]
            val current = if (raw.isNullOrBlank()) {
                DefaultSeedData.createDefaultAppData()
            } else {
                runCatching { adapter.fromJson(raw) }.getOrNull()
                    ?: DefaultSeedData.createDefaultAppData()
            }
            val updated = if (!current.prof.containsKey(DefaultSeedData.WINTER_PRESET_NAME)) {
                current.copy(prof = current.prof + (DefaultSeedData.WINTER_PRESET_NAME to DefaultSeedData.winterBells()))
            } else {
                current
            }
            prefs[KEY_APP_DATA] = adapter.toJson(updated)
            prefs[KEY_WINTER_PRESET_SEEDED] = true
        }
    }

    suspend fun updateData(transform: (AppData) -> AppData): AppData {
        var updated = DefaultSeedData.createDefaultAppData()
        context.periodTimerDataStore.edit { prefs ->
            val current = prefs[KEY_APP_DATA]?.let { runCatching { adapter.fromJson(it) }.getOrNull() }
                ?: DefaultSeedData.createDefaultAppData()
            updated = pruneOldOverrides(transform(current))
            prefs[KEY_APP_DATA] = adapter.toJson(updated)
        }
        return updated
    }

    private fun pruneOldOverrides(data: AppData, today: LocalDate = LocalDate.now()): AppData {
        val cutoff = today.minusDays(60)
        val filteredOv = data.ov.filterKeys { iso ->
            val parsed = runCatching { LocalDate.parse(iso) }.getOrNull()
            parsed == null || !parsed.isBefore(cutoff)
        }
        val filteredPn = data.pn.filterKeys { key ->
            val datePart = key.substringBeforeLast("-", "")
            val parsed = runCatching { LocalDate.parse(datePart) }.getOrNull()
            parsed == null || !parsed.isBefore(cutoff)
        }
        return if (filteredOv.size == data.ov.size && filteredPn.size == data.pn.size) {
            data
        } else {
            data.copy(ov = filteredOv, pn = filteredPn)
        }
    }

    suspend fun savePeriodEdit(
        date: LocalDate,
        periodIndex: Int,
        newText: String,
        permanent: Boolean,
        note: String,
        newTopic: String
    ): AppData = updateData { current ->
        val iso = ScheduleEngine.isoDate(date)
        val trimmed = newText.trim()
        val key = periodIndex.toString()

        var nextTt = current.tt
        var nextBaseTt = current.baseTt
        val nextOv = current.ov.toMutableMap()

        if (permanent) {
            if (nextBaseTt.isEmpty()) {
                nextBaseTt = current.tt
            }
            val wk = ScheduleEngine.weekdayKey(date)
            if (wk != null) {
                val mutableRow = current.tt[wk]?.toMutableList() ?: MutableList(8) { "" }
                while (mutableRow.size <= periodIndex) mutableRow.add("")
                mutableRow[periodIndex] = trimmed
                nextTt = current.tt + (wk to mutableRow)
            }
            // Remove any one-day override for that date and period
            val dayMap = nextOv[iso]?.toMutableMap()
            if (dayMap != null) {
                dayMap.remove(key)
                if (dayMap.isEmpty()) nextOv.remove(iso) else nextOv[iso] = dayMap
            }
        } else {
            val dayMap = nextOv[iso]?.toMutableMap() ?: mutableMapOf()
            dayMap[key] = trimmed
            nextOv[iso] = dayMap
        }

        val noteKey = ScheduleEngine.periodNoteKey(date, periodIndex)
        val nextPn = current.pn.toMutableMap()
        if (note.isBlank()) {
            nextPn.remove(noteKey)
        } else {
            nextPn[noteKey] = note.trim()
        }

        val nextTp = addTopicToMap(current.tp, trimmed, newTopic, date)

        current.copy(
            tt = nextTt,
            baseTt = nextBaseTt,
            ov = nextOv,
            pn = nextPn,
            tp = nextTp
        )
    }

    suspend fun saveNoteAndTopicOnly(
        date: LocalDate,
        periodIndex: Int,
        effectiveText: String,
        note: String,
        newTopic: String
    ): AppData = updateData { current ->
        val noteKey = ScheduleEngine.periodNoteKey(date, periodIndex)
        val nextPn = current.pn.toMutableMap()
        if (note.isBlank()) nextPn.remove(noteKey) else nextPn[noteKey] = note.trim()
        val nextTp = addTopicToMap(current.tp, effectiveText, newTopic, date)
        current.copy(pn = nextPn, tp = nextTp)
    }

    private fun addTopicToMap(
        existing: Map<String, List<TopicEntry>>,
        periodRawText: String,
        newTopic: String,
        date: LocalDate
    ): Map<String, List<TopicEntry>> {
        val cleanTopic = newTopic.trim()
        val classKey = ScheduleEngine.classKey(periodRawText)
        if (cleanTopic.isEmpty() || classKey.isEmpty()) return existing

        val list = existing[classKey].orEmpty().toMutableList()
        val entry = TopicEntry(d = ScheduleEngine.topicDateStamp(date), t = cleanTopic)
        list.add(0, entry)
        val trimmedList = list.take(20)
        return existing + (classKey to trimmedList)
    }

    suspend fun addTopicForClass(
        classKeyRaw: String,
        topicText: String,
        date: LocalDate = LocalDate.now()
    ): AppData = updateData { current ->
        val cleanKey = ScheduleEngine.classKey(classKeyRaw)
        val nextTp = addTopicToMap(current.tp, classKeyRaw, topicText, date)
        val nextHiddenKeys = if (cleanKey.isNotEmpty()) {
            current.hiddenNoteKeys.filterNot { ScheduleEngine.classKey(it) == cleanKey }
        } else {
            current.hiddenNoteKeys
        }
        current.copy(tp = nextTp, hiddenNoteKeys = nextHiddenKeys)
    }

    suspend fun hideNoteGrade(gradeKey: String): AppData = updateData { current ->
        val norm = gradeKey.trim().uppercase()
        if (norm.isEmpty()) return@updateData current
        val next = (current.hiddenNoteGrades + norm).distinct()
        current.copy(hiddenNoteGrades = next)
    }

    suspend fun unhideNoteGrade(gradeKey: String): AppData = updateData { current ->
        val norm = gradeKey.trim().uppercase()
        current.copy(hiddenNoteGrades = current.hiddenNoteGrades.filterNot { it.equals(norm, ignoreCase = true) })
    }

    suspend fun hideNoteSection(sectionKey: String): AppData = updateData { current ->
        val norm = sectionKey.trim().uppercase()
        if (norm.isEmpty()) return@updateData current
        val next = (current.hiddenNoteSections + norm).distinct()
        current.copy(hiddenNoteSections = next)
    }

    suspend fun unhideNoteSection(sectionKey: String): AppData = updateData { current ->
        val norm = sectionKey.trim().uppercase()
        current.copy(hiddenNoteSections = current.hiddenNoteSections.filterNot { it.equals(norm, ignoreCase = true) })
    }

    suspend fun hideNoteSubject(subjectKey: String): AppData = updateData { current ->
        val norm = subjectKey.trim().uppercase()
        if (norm.isEmpty()) return@updateData current
        val next = (current.hiddenNoteSubjects + norm).distinct()
        current.copy(hiddenNoteSubjects = next)
    }

    suspend fun unhideNoteSubject(subjectKey: String): AppData = updateData { current ->
        val norm = subjectKey.trim().uppercase()
        current.copy(hiddenNoteSubjects = current.hiddenNoteSubjects.filterNot { it.equals(norm, ignoreCase = true) })
    }

    suspend fun hideNoteKey(classKeyRaw: String): AppData = updateData { current ->
        val norm = ScheduleEngine.classKey(classKeyRaw)
        if (norm.isEmpty()) return@updateData current
        val next = (current.hiddenNoteKeys + norm).distinct()
        current.copy(hiddenNoteKeys = next)
    }

    suspend fun unhideNoteKey(classKeyRaw: String): AppData = updateData { current ->
        val norm = ScheduleEngine.classKey(classKeyRaw)
        current.copy(hiddenNoteKeys = current.hiddenNoteKeys.filterNot { ScheduleEngine.classKey(it) == norm })
    }

    suspend fun unhideAllNotes(): AppData = updateData { current ->
        current.copy(
            hiddenNoteGrades = emptyList(),
            hiddenNoteSections = emptyList(),
            hiddenNoteSubjects = emptyList(),
            hiddenNoteKeys = emptyList()
        )
    }

    suspend fun updateTopicForClass(
        classKeyRaw: String,
        index: Int,
        newText: String
    ): AppData = updateData { current ->
        val key = ScheduleEngine.classKey(classKeyRaw)
        val clean = newText.trim()
        val list = current.tp[key]?.toMutableList() ?: return@updateData current
        if (index !in list.indices || clean.isEmpty()) return@updateData current
        list[index] = list[index].copy(t = clean)
        current.copy(tp = current.tp + (key to list))
    }

    suspend fun deleteTopicForClass(
        classKeyRaw: String,
        index: Int
    ): AppData = updateData { current ->
        val key = ScheduleEngine.classKey(classKeyRaw)
        val list = current.tp[key]?.toMutableList() ?: return@updateData current
        if (index !in list.indices) return@updateData current
        list.removeAt(index)
        val nextTp = if (list.isEmpty()) current.tp - key else current.tp + (key to list)
        current.copy(tp = nextTp)
    }

    suspend fun deleteSelectedTopics(
        selections: Map<String, Set<Int>>
    ): Pair<AppData, Int> {
        var deletedCount = 0
        val updated = updateData { current ->
            val (nextTp, removed) = applyBulkTopicDeletion(current.tp, selections)
            deletedCount = removed
            if (removed == 0) current else current.copy(tp = nextTp)
        }
        return updated to deletedCount
    }

    suspend fun saveSyllabusTrack(
        grade: String,
        subject: String,
        sections: List<String>
    ): AppData = updateData { current ->
        current.copy(
            syllabus = SyllabusSyncEngine.upsertTrack(
                tracks = current.syllabus,
                grade = grade,
                subject = subject,
                sections = sections
            )
        )
    }

    suspend fun deleteSyllabusTrack(trackKey: String): AppData = updateData { current ->
        current.copy(syllabus = SyllabusSyncEngine.deleteTrack(current.syllabus, trackKey))
    }

    suspend fun addSyllabusChapters(trackKey: String, rawTitles: List<String>): AppData = updateData { current ->
        current.copy(syllabus = SyllabusSyncEngine.addChaptersBulk(current.syllabus, trackKey, rawTitles))
    }

    suspend fun toggleSyllabusChapterSection(
        trackKey: String,
        chapterId: String,
        section: String
    ): AppData = updateData { current ->
        current.copy(
            syllabus = SyllabusSyncEngine.toggleChapterSection(
                tracks = current.syllabus,
                trackKey = trackKey,
                chapterId = chapterId,
                section = section
            )
        )
    }

    suspend fun deleteSyllabusChapter(trackKey: String, chapterId: String): AppData = updateData { current ->
        current.copy(syllabus = SyllabusSyncEngine.deleteChapter(current.syllabus, trackKey, chapterId))
    }

    suspend fun swapPeriods(
        date: LocalDate,
        periodIndexA: Int,
        periodIndexB: Int,
        permanent: Boolean
    ): AppData = updateData { current ->
        if (periodIndexA == periodIndexB) return@updateData current
        val textA = ScheduleEngine.effectivePeriodText(current, date, periodIndexA)
        val textB = ScheduleEngine.effectivePeriodText(current, date, periodIndexB)
        val iso = ScheduleEngine.isoDate(date)

        var nextTt = current.tt
        var nextBaseTt = current.baseTt
        val nextOv = current.ov.toMutableMap()

        if (permanent) {
            if (nextBaseTt.isEmpty()) {
                nextBaseTt = current.tt
            }
            val wk = ScheduleEngine.weekdayKey(date)
            if (wk != null) {
                val row = current.tt[wk]?.toMutableList() ?: MutableList(8) { "" }
                while (row.size < 8) row.add("")
                row[periodIndexA] = textB
                row[periodIndexB] = textA
                nextTt = current.tt + (wk to row)
            }
            val dayMap = nextOv[iso]?.toMutableMap()
            if (dayMap != null) {
                dayMap.remove(periodIndexA.toString())
                dayMap.remove(periodIndexB.toString())
                if (dayMap.isEmpty()) nextOv.remove(iso) else nextOv[iso] = dayMap
            }
        } else {
            val dayMap = nextOv[iso]?.toMutableMap() ?: mutableMapOf()
            dayMap[periodIndexA.toString()] = textB
            dayMap[periodIndexB.toString()] = textA
            nextOv[iso] = dayMap
        }

        current.copy(tt = nextTt, baseTt = nextBaseTt, ov = nextOv)
    }

    suspend fun undoDayPeriodChange(date: LocalDate, periodIndex: Int): AppData = updateData { current ->
        val iso = ScheduleEngine.isoDate(date)
        val nextOv = current.ov.toMutableMap()
        val dayMap = nextOv[iso]?.toMutableMap()
        if (dayMap != null) {
            dayMap.remove(periodIndex.toString())
            if (dayMap.isEmpty()) nextOv.remove(iso) else nextOv[iso] = dayMap
        }
        current.copy(ov = nextOv)
    }

    suspend fun resetDayChanges(date: LocalDate): AppData = updateData { current ->
        val iso = ScheduleEngine.isoDate(date)
        val nextOv = current.ov - iso
        val nextHol = current.hol - iso
        val nextSched = current.sched - iso
        val nextPn = current.pn.filterKeys { !it.startsWith("$iso-") }
        current.copy(ov = nextOv, hol = nextHol, sched = nextSched, pn = nextPn)
    }

    suspend fun setNoSchoolDay(date: LocalDate, isNoSchool: Boolean): AppData = updateData { current ->
        val iso = ScheduleEngine.isoDate(date)
        val nextHol = if (isNoSchool) current.hol + (iso to true) else current.hol - iso
        current.copy(hol = nextHol)
    }

    suspend fun assignBellScheduleForDate(date: LocalDate, scheduleName: String?): AppData = updateData { current ->
        val iso = ScheduleEngine.isoDate(date)
        val nextSched = if (scheduleName.isNullOrBlank()) {
            current.sched - iso
        } else {
            current.sched + (iso to scheduleName)
        }
        current.copy(sched = nextSched)
    }

    suspend fun saveBellSchedule(
        scheduleName: String?,
        slots: List<BellSlot>,
        activateForAllDays: Boolean = true
    ): AppData = updateData { current ->
        applySaveBellSchedule(
            current = current,
            scheduleName = scheduleName,
            slots = slots,
            activateForAllDays = activateForAllDays
        )
    }

    suspend fun createBellScheduleCopy(
        newName: String,
        sourceSlots: List<BellSlot>,
        activateForAllDays: Boolean = true
    ): AppData = updateData { current ->
        applyCreateBellScheduleCopy(
            current = current,
            newName = newName,
            sourceSlots = sourceSlots,
            activateForAllDays = activateForAllDays
        )
    }

    suspend fun deleteBellSchedule(scheduleName: String): AppData = updateData { current ->
        val nextProf = current.prof - scheduleName
        val nextSched = current.sched.filterValues { it != scheduleName }
        val nextActive = if (current.activeProfile == scheduleName) null else current.activeProfile
        current.copy(prof = nextProf, sched = nextSched, activeProfile = nextActive)
    }

    suspend fun setActiveBellSchedule(scheduleName: String?): AppData = updateData { current ->
        applySetActiveBellSchedule(current = current, scheduleName = scheduleName)
    }

    suspend fun applyParsedBellSchedule(
        targetPresetName: String?,
        slots: List<BellSlot>,
        activateForAllDays: Boolean
    ): AppData = updateData { current ->
        applySaveBellSchedule(
            current = current,
            scheduleName = targetPresetName?.trim().takeUnless { it.isNullOrEmpty() },
            slots = slots,
            activateForAllDays = activateForAllDays
        )
    }

    suspend fun addHolidayRange(name: String, fromDate: LocalDate, toDate: LocalDate): AppData = updateData { current ->
        val entry = HolidayRange(
            a = ScheduleEngine.isoDate(fromDate),
            b = ScheduleEngine.isoDate(toDate),
            n = name.trim().ifEmpty { "Holiday" }
        )
        current.copy(hr = (current.hr + entry).sortedBy { it.a })
    }

    suspend fun removeHolidayRange(index: Int): AppData = updateData { current ->
        if (index !in current.hr.indices) return@updateData current
        val next = current.hr.toMutableList().apply { removeAt(index) }
        current.copy(hr = next)
    }

    suspend fun toggleMuteForDate(date: LocalDate): AppData = updateData { current ->
        val iso = ScheduleEngine.isoDate(date)
        val nextMuted = if (current.mutedDate == iso) null else iso
        current.copy(mutedDate = nextMuted)
    }

    suspend fun applySpreadsheetImport(result: SpreadsheetImportResult): AppData = updateData { current ->
        if (!result.success) return@updateData current
        val todayIso = ScheduleEngine.isoDate(LocalDate.now())
        val updatedBells = result.bells != null
        current.copy(
            tt = result.timetable ?: current.tt,
            baseTt = result.timetable ?: current.baseTt,
            bells = result.bells ?: current.bells,
            activeProfile = if (updatedBells) null else current.activeProfile,
            sched = if (updatedBells) current.sched - todayIso else current.sched,
            teacher = result.teacherName?.takeIf { it.isNotBlank() } ?: current.teacher,
            // Importing clears one-day overrides, but keeps notes, topics, holidays and schedules
            ov = emptyMap()
        )
    }

    /**
     * Replaces Monday–Saturday weekly period slots (I–VIII) and snapshots them as the teacher's
     * default baseline timetable while preserving class teaching notes, bell timing presets,
     * holidays, and theme preferences.
     */
    suspend fun replaceWeeklyTimetable(
        newGrid: Map<String, List<String>>,
        updatedTeacherName: String? = null
    ): AppData = updateData { current ->
        val normalized = linkedMapOf<String, List<String>>()
        for (dayNum in 1..6) {
            val key = dayNum.toString()
            val row = newGrid[key].orEmpty()
            normalized[key] = List(8) { idx -> row.getOrNull(idx)?.trim().orEmpty() }
        }
        current.copy(
            tt = normalized,
            baseTt = normalized,
            teacher = updatedTeacherName?.trim()?.takeIf { it.isNotEmpty() } ?: current.teacher,
            ov = emptyMap()
        )
    }

    /**
     * Restores the teacher's saved default/uploaded weekly timetable and clears all temporary
     * one-day overrides while preserving notes, bell timings, holidays, syllabus, and settings.
     */
    suspend fun resetWeeklyTimetableToDefault(): AppData = updateData { current ->
        applyResetWeeklyTimetable(current)
    }

    suspend fun resetToOriginalTimetable(): AppData = updateData { current ->
        DefaultSeedData.createDefaultAppData(keepTheme = current.theme)
    }

    fun exportBackupJson(data: AppData): String = adapter.toJson(data)

    fun validateAndParseBackupJson(rawJson: String): Result<AppData> {
        return try {
            val jsonObj = JSONObject(rawJson)
            if (!jsonObj.has("tt") || !jsonObj.has("bells")) {
                return Result.failure(IllegalArgumentException("Backup JSON must include both \"tt\" and \"bells\"."))
            }
            val bellsArr = jsonObj.optJSONArray("bells")
            val ttObj = jsonObj.optJSONObject("tt")
            if (bellsArr == null || bellsArr.length() == 0 || ttObj == null || ttObj.length() == 0) {
                return Result.failure(IllegalArgumentException("\"tt\" and \"bells\" cannot be empty."))
            }
            val parsed = adapter.fromJson(rawJson)
                ?: return Result.failure(IllegalArgumentException("Could not decode backup JSON."))
            if (parsed.bells.isEmpty() || parsed.tt.isEmpty()) {
                return Result.failure(IllegalArgumentException("Parsed timetable or bells were empty."))
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid JSON format: ${e.message}"))
        }
    }

    suspend fun restoreBackup(data: AppData): AppData = updateData {
        if (data.baseTt.isEmpty()) data.copy(baseTt = data.tt) else data
    }

    suspend fun applySelectiveBackupImport(
        archive: ParsedBackupArchive,
        selectedModules: Set<BackupModule>,
        notesImportMode: NotesImportMode
    ): AppData = updateData { current ->
        ModularBackupArchiver.applySelectiveImport(
            current = current,
            archive = archive,
            selectedModules = selectedModules,
            notesImportMode = notesImportMode
        )
    }

    companion object {
        private val KEY_APP_DATA = stringPreferencesKey("period_timer_app_data_json")
        private val KEY_WINTER_PRESET_SEEDED = booleanPreferencesKey("winter_preset_seeded_v1")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed_v2")

        /**
         * Pure helper for deleting multiple (classKey -> indices) topic entries safely in one pass.
         * Removes indices in descending order per class and drops empty class keys automatically.
         */
        fun applyBulkTopicDeletion(
            existingTp: Map<String, List<TopicEntry>>,
            selections: Map<String, Set<Int>>
        ): Pair<Map<String, List<TopicEntry>>, Int> {
            if (selections.isEmpty()) return existingTp to 0
            val nextTp = existingTp.toMutableMap()
            var removedTotal = 0
            selections.forEach { (rawKey, indices) ->
                val normKey = ScheduleEngine.classKey(rawKey).ifEmpty { rawKey }
                val actualKey = when {
                    nextTp.containsKey(normKey) -> normKey
                    nextTp.containsKey(rawKey) -> rawKey
                    else -> return@forEach
                }
                val mutableList = nextTp[actualKey]?.toMutableList() ?: return@forEach
                val descending = indices.filter { it in mutableList.indices }.sortedDescending()
                if (descending.isEmpty()) return@forEach
                descending.forEach { idx ->
                    mutableList.removeAt(idx)
                    removedTotal++
                }
                if (mutableList.isEmpty()) {
                    nextTp.remove(actualKey)
                } else {
                    nextTp[actualKey] = mutableList
                }
            }
            return nextTp to removedTotal
        }

        /**
         * Pure helper for saving a bell schedule (Default when [scheduleName] is null/blank, or a
         * named preset in [AppData.prof]). When [activateForAllDays] is true, activates that
         * schedule globally and clears any stale per-date override on [today] while preserving
         * explicit overrides scheduled for other dates.
         */
        fun applySaveBellSchedule(
            current: AppData,
            scheduleName: String?,
            slots: List<BellSlot>,
            activateForAllDays: Boolean = true,
            today: LocalDate = LocalDate.now()
        ): AppData {
            val sorted = slots.sortedBy { it.s }
            val trimmedName = scheduleName?.trim().orEmpty()
            val nextSched = if (activateForAllDays) {
                current.sched - ScheduleEngine.isoDate(today)
            } else {
                current.sched
            }
            return if (trimmedName.isEmpty()) {
                current.copy(
                    bells = sorted,
                    activeProfile = if (activateForAllDays) null else current.activeProfile,
                    sched = nextSched
                )
            } else {
                current.copy(
                    prof = current.prof + (trimmedName to sorted),
                    activeProfile = if (activateForAllDays) trimmedName else current.activeProfile,
                    sched = nextSched
                )
            }
        }

        /**
         * Pure helper for creating a named copy of bell slots and optionally activating it immediately.
         */
        fun applyCreateBellScheduleCopy(
            current: AppData,
            newName: String,
            sourceSlots: List<BellSlot>,
            activateForAllDays: Boolean = true,
            today: LocalDate = LocalDate.now()
        ): AppData {
            val trimmed = newName.trim()
            if (trimmed.isEmpty()) return current
            return applySaveBellSchedule(
                current = current,
                scheduleName = trimmed,
                slots = sourceSlots,
                activateForAllDays = activateForAllDays,
                today = today
            )
        }

        /**
         * Pure helper for switching the global active bell schedule and clearing any stale
         * single-day override on [today] so the Now screen updates immediately.
         */
        fun applySetActiveBellSchedule(
            current: AppData,
            scheduleName: String?,
            today: LocalDate = LocalDate.now()
        ): AppData {
            val resolved = scheduleName?.takeIf { current.prof.containsKey(it) }
            val nextSched = current.sched - ScheduleEngine.isoDate(today)
            return current.copy(
                activeProfile = resolved,
                sched = nextSched
            )
        }

        /**
         * Pure helper for resetting the weekly timetable back to the teacher's saved default/uploaded
         * baseline timetable while clearing temporary day overrides and preserving notes, bells, and holidays.
         */
        fun applyResetWeeklyTimetable(current: AppData): AppData {
            val baseline = if (current.baseTt.isNotEmpty()) {
                current.baseTt
            } else {
                DefaultSeedData.defaultTimetable()
            }
            return current.copy(
                tt = baseline,
                ov = emptyMap()
            )
        }
    }
}
