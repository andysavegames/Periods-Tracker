package com.example.domain

import com.example.data.SharedMoshi
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.HolidayRange
import com.example.model.SyllabusSubjectTrack
import com.example.model.TopicEntry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class BackupModule(
    val id: String,
    val title: String,
    val description: String
) {
    BELL_TIMINGS(
        id = "bells",
        title = "Bell Timings",
        description = "Default schedule, saved presets (e.g. Winter), active preset & date overrides"
    ),
    TIMETABLE(
        id = "timetable",
        title = "Teacher Timetable",
        description = "Mon–Sat period grid, teacher name & one-day period changes"
    ),
    NOTES(
        id = "notes",
        title = "Teaching Notes",
        description = "All class topic logs, today's reminders & hidden filters (+ readable .txt)"
    ),
    HOLIDAYS_SETTINGS(
        id = "holidays_settings",
        title = "Holidays & Settings",
        description = "Holiday ranges, no-school days, theme, clock & alert preferences"
    )
}

enum class NotesImportMode(val label: String) {
    MERGE("Merge (keep existing + add new)"),
    REPLACE("Replace existing notes")
}

data class BackupManifest(
    val formatVersion: Int = 2,
    val exportedDate: String,
    val teacherName: String = "",
    val includedModules: List<String> = emptyList(),
    val bellScheduleCount: Int = 0,
    val timetableClassCount: Int = 0,
    val notesEntryCount: Int = 0,
    val notesClassCount: Int = 0,
    val holidayRangeCount: Int = 0
)

data class BellsBackupPayload(
    val bells: List<BellSlot> = emptyList(),
    val prof: Map<String, List<BellSlot>> = emptyMap(),
    val activeProfile: String? = null,
    val sched: Map<String, String> = emptyMap()
)

data class TimetableBackupPayload(
    val tt: Map<String, List<String>> = emptyMap(),
    val teacher: String = "",
    val ov: Map<String, Map<String, String>> = emptyMap()
)

data class NotesBackupPayload(
    val tp: Map<String, List<TopicEntry>> = emptyMap(),
    val pn: Map<String, String> = emptyMap(),
    val hiddenNoteGrades: List<String> = emptyList(),
    val hiddenNoteSections: List<String> = emptyList(),
    val hiddenNoteSubjects: List<String> = emptyList(),
    val hiddenNoteKeys: List<String> = emptyList(),
    val syllabus: List<SyllabusSubjectTrack> = emptyList()
)

data class HolidaysSettingsBackupPayload(
    val hr: List<HolidayRange> = emptyList(),
    val hol: Map<String, Boolean> = emptyMap(),
    val theme: String = "auto",
    val lead: Int = 5,
    val notif: Boolean = true,
    val h24: Boolean = false,
    val snd: Boolean = false,
    val ongoing: Boolean = true,
    val ongoingSchoolHoursOnly: Boolean = true,
    val deskLock: Boolean = true,
    val labFreeEnabled: Boolean = false,
    val labFreeRule: String = "free_or_non_computer",
    val labTeacherName: String = "",
    val labTeacherTt: Map<String, List<String>> = emptyMap(),
    val voiceAnnounce: Boolean = false,
    val chimeStyle: String = "default",
    val customChimeUri: String = "",
    val customChimeTitle: String = "",
    val githubRepo: String = ""
)

data class ParsedBackupArchive(
    val sourceFormatLabel: String,
    val exportedDate: String?,
    val teacherName: String?,
    val bellsPayload: BellsBackupPayload? = null,
    val timetablePayload: TimetableBackupPayload? = null,
    val notesPayload: NotesBackupPayload? = null,
    val holidaysSettingsPayload: HolidaysSettingsBackupPayload? = null
) {
    val availableModules: Set<BackupModule>
        get() = buildSet {
            if (bellsPayload != null) add(BackupModule.BELL_TIMINGS)
            if (timetablePayload != null) add(BackupModule.TIMETABLE)
            if (notesPayload != null) add(BackupModule.NOTES)
            if (holidaysSettingsPayload != null) add(BackupModule.HOLIDAYS_SETTINGS)
        }

    fun summaryFor(module: BackupModule): String = when (module) {
        BackupModule.BELL_TIMINGS -> {
            val p = bellsPayload ?: return "Not included"
            val totalSchedules = 1 + p.prof.size
            val activeLabel = p.activeProfile ?: "Default"
            "$totalSchedules ${if (totalSchedules == 1) "schedule" else "schedules"}  •  Active: $activeLabel"
        }
        BackupModule.TIMETABLE -> {
            val p = timetablePayload ?: return "Not included"
            val count = p.tt.values.sumOf { row -> row.count { it.isNotBlank() } }
            val namePart = p.teacher.trim().takeIf { it.isNotEmpty() }?.let { "  •  $it" }.orEmpty()
            "$count weekly classes$namePart"
        }
        BackupModule.NOTES -> {
            val p = notesPayload ?: return "Not included"
            val classes = p.tp.count { it.value.isNotEmpty() }
            val entries = p.tp.values.sumOf { it.size }
            "$entries ${if (entries == 1) "note" else "notes"} across $classes ${if (classes == 1) "class" else "classes"}"
        }
        BackupModule.HOLIDAYS_SETTINGS -> {
            val p = holidaysSettingsPayload ?: return "Not included"
            val hCount = p.hr.size
            "$hCount holiday ${if (hCount == 1) "range" else "ranges"}  •  Theme: ${p.theme}"
        }
    }
}

/**
 * Pure offline serializer/deserializer for Period Timer modular ZIP backups
 * (plus backward-compatible legacy JSON inspection for selective restore).
 */
object ModularBackupArchiver {

    const val FILE_MANIFEST = "manifest.json"
    const val FILE_BELLS = "bells.json"
    const val FILE_TIMETABLE = "timetable.json"
    const val FILE_NOTES = "notes.json"
    const val FILE_NOTES_READABLE = "notes_readable.txt"
    const val FILE_HOLIDAYS_SETTINGS = "holidays_settings.json"

    private val manifestAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(BackupManifest::class.java)
    }
    private val bellsAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(BellsBackupPayload::class.java)
    }
    private val timetableAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(TimetableBackupPayload::class.java)
    }
    private val notesAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(NotesBackupPayload::class.java)
    }
    private val holidaysSettingsAdapter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SharedMoshi.instance.adapter(HolidaysSettingsBackupPayload::class.java)
    }
    private val legacyAppDataAdapter get() = SharedMoshi.appDataAdapter

    fun suggestedBackupZipFileName(exportDate: LocalDate = LocalDate.now()): String {
        return "PeriodTimer_Backup_${exportDate}.zip"
    }

    fun currentModuleSummary(data: AppData, module: BackupModule): String = when (module) {
        BackupModule.BELL_TIMINGS -> {
            val totalSchedules = 1 + data.prof.size
            val activeLabel = data.activeProfile ?: "Default"
            "$totalSchedules ${if (totalSchedules == 1) "schedule" else "schedules"}  •  Active: $activeLabel"
        }
        BackupModule.TIMETABLE -> {
            val count = data.tt.values.sumOf { row -> row.count { it.isNotBlank() } }
            val namePart = data.teacher.trim().takeIf { it.isNotEmpty() }?.let { "  •  $it" }.orEmpty()
            "$count weekly classes$namePart"
        }
        BackupModule.NOTES -> {
            val classes = data.tp.count { it.value.isNotEmpty() }
            val entries = data.tp.values.sumOf { it.size }
            "$entries ${if (entries == 1) "note" else "notes"} across $classes ${if (classes == 1) "class" else "classes"}"
        }
        BackupModule.HOLIDAYS_SETTINGS -> {
            val hCount = data.hr.size
            "$hCount holiday ${if (hCount == 1) "range" else "ranges"}  •  Theme: ${data.theme}"
        }
    }

    fun createBackupZipBytes(
        data: AppData,
        selectedModules: Set<BackupModule>,
        exportDate: LocalDate = LocalDate.now()
    ): ByteArray {
        require(selectedModules.isNotEmpty()) { "Select at least one backup category." }

        val manifest = BackupManifest(
            formatVersion = 2,
            exportedDate = exportDate.toString(),
            teacherName = data.teacher,
            includedModules = BackupModule.entries.filter { it in selectedModules }.map { it.id },
            bellScheduleCount = if (BackupModule.BELL_TIMINGS in selectedModules) 1 + data.prof.size else 0,
            timetableClassCount = if (BackupModule.TIMETABLE in selectedModules) {
                data.tt.values.sumOf { row -> row.count { it.isNotBlank() } }
            } else 0,
            notesEntryCount = if (BackupModule.NOTES in selectedModules) data.tp.values.sumOf { it.size } else 0,
            notesClassCount = if (BackupModule.NOTES in selectedModules) data.tp.count { it.value.isNotEmpty() } else 0,
            holidayRangeCount = if (BackupModule.HOLIDAYS_SETTINGS in selectedModules) data.hr.size else 0
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeUtf8Entry(zos, FILE_MANIFEST, manifestAdapter.toJson(manifest))

            if (BackupModule.BELL_TIMINGS in selectedModules) {
                val payload = BellsBackupPayload(
                    bells = data.bells,
                    prof = data.prof,
                    activeProfile = data.activeProfile,
                    sched = data.sched
                )
                writeUtf8Entry(zos, FILE_BELLS, bellsAdapter.toJson(payload))
            }

            if (BackupModule.TIMETABLE in selectedModules) {
                val payload = TimetableBackupPayload(
                    tt = data.tt,
                    teacher = data.teacher,
                    ov = data.ov
                )
                writeUtf8Entry(zos, FILE_TIMETABLE, timetableAdapter.toJson(payload))
            }

            if (BackupModule.NOTES in selectedModules) {
                val payload = NotesBackupPayload(
                    tp = data.tp,
                    pn = data.pn,
                    hiddenNoteGrades = data.hiddenNoteGrades,
                    hiddenNoteSections = data.hiddenNoteSections,
                    hiddenNoteSubjects = data.hiddenNoteSubjects,
                    hiddenNoteKeys = data.hiddenNoteKeys,
                    syllabus = data.syllabus
                )
                writeUtf8Entry(zos, FILE_NOTES, notesAdapter.toJson(payload))

                // Include a human-readable plain-text copy of all saved teaching notes
                val exportableNotes = data.tp.entries
                    .filter { it.value.isNotEmpty() }
                    .sortedBy { NotesHierarchyBuilder.naturalSortKey(it.key) }
                    .map { (classKey, topics) ->
                        val parsed = ScheduleEngine.parsePeriodText(classKey)
                        ExportableClassNotes(
                            classKey = classKey,
                            subject = parsed.subject,
                            className = parsed.className,
                            weekdayLabels = emptyList(),
                            topics = topics
                        )
                    }
                val readableTxt = NotesExporter.formatFilteredLog(
                    teacherName = data.teacher,
                    exportDate = exportDate,
                    filterLabel = "All Saved Teaching Notes (Backup Copy)",
                    searchQuery = "",
                    groups = exportableNotes
                )
                writeUtf8Entry(zos, FILE_NOTES_READABLE, readableTxt)
            }

            if (BackupModule.HOLIDAYS_SETTINGS in selectedModules) {
                val payload = HolidaysSettingsBackupPayload(
                    hr = data.hr,
                    hol = data.hol,
                    theme = data.theme,
                    lead = data.lead,
                    notif = data.notif,
                    h24 = data.h24,
                    snd = data.snd,
                    ongoing = data.ongoing,
                    ongoingSchoolHoursOnly = data.ongoingSchoolHoursOnly,
                    deskLock = data.deskLock,
                    labFreeEnabled = data.labFreeEnabled,
                    labFreeRule = data.labFreeRule,
                    labTeacherName = data.labTeacherName,
                    labTeacherTt = data.labTeacherTt,
                    voiceAnnounce = data.voiceAnnounce,
                    chimeStyle = data.chimeStyle,
                    customChimeUri = data.customChimeUri,
                    customChimeTitle = data.customChimeTitle,
                    githubRepo = data.githubRepo
                )
                writeUtf8Entry(zos, FILE_HOLIDAYS_SETTINGS, holidaysSettingsAdapter.toJson(payload))
            }
        }
        return baos.toByteArray()
    }

    /**
     * Inspects either a Modular ZIP backup or a legacy JSON backup file,
     * returning a structured preview with selectable modules.
     */
    fun inspectBackupBytes(bytes: ByteArray): Result<ParsedBackupArchive> {
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selected backup file is empty."))
        }
        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        return if (isZip) {
            inspectZipBytes(bytes)
        } else {
            inspectLegacyJsonText(bytes.toString(Charsets.UTF_8))
        }
    }

    fun inspectLegacyJsonText(rawJson: String): Result<ParsedBackupArchive> {
        return runCatching {
            val trimmed = rawJson.trim()
            if (!trimmed.startsWith("{")) {
                throw IllegalArgumentException("File is neither a Period Timer .zip backup nor valid JSON.")
            }
            val parsed = legacyAppDataAdapter.fromJson(trimmed)
                ?: throw IllegalArgumentException("Could not decode backup JSON.")
            if (parsed.bells.isEmpty() && parsed.tt.isEmpty() && parsed.tp.isEmpty()) {
                throw IllegalArgumentException("Backup JSON contained no timetable, bells, or notes.")
            }
            ParsedBackupArchive(
                sourceFormatLabel = "Legacy JSON Backup",
                exportedDate = null,
                teacherName = parsed.teacher.takeIf { it.isNotBlank() },
                bellsPayload = if (parsed.bells.isNotEmpty()) {
                    BellsBackupPayload(
                        bells = parsed.bells,
                        prof = parsed.prof,
                        activeProfile = parsed.activeProfile,
                        sched = parsed.sched
                    )
                } else null,
                timetablePayload = if (parsed.tt.isNotEmpty()) {
                    TimetableBackupPayload(
                        tt = parsed.tt,
                        teacher = parsed.teacher,
                        ov = parsed.ov
                    )
                } else null,
                notesPayload = NotesBackupPayload(
                    tp = parsed.tp,
                    pn = parsed.pn,
                    hiddenNoteGrades = parsed.hiddenNoteGrades,
                    hiddenNoteSections = parsed.hiddenNoteSections,
                    hiddenNoteSubjects = parsed.hiddenNoteSubjects,
                    hiddenNoteKeys = parsed.hiddenNoteKeys,
                    syllabus = parsed.syllabus
                ),
                holidaysSettingsPayload = HolidaysSettingsBackupPayload(
                    hr = parsed.hr,
                    hol = parsed.hol,
                    theme = parsed.theme,
                    lead = parsed.lead,
                    notif = parsed.notif,
                    h24 = parsed.h24,
                    snd = parsed.snd,
                    ongoing = parsed.ongoing,
                    ongoingSchoolHoursOnly = parsed.ongoingSchoolHoursOnly,
                    deskLock = parsed.deskLock,
                    labFreeEnabled = parsed.labFreeEnabled,
                    labFreeRule = parsed.labFreeRule,
                    labTeacherName = parsed.labTeacherName,
                    labTeacherTt = parsed.labTeacherTt,
                    voiceAnnounce = parsed.voiceAnnounce,
                    chimeStyle = parsed.chimeStyle,
                    customChimeUri = parsed.customChimeUri,
                    customChimeTitle = parsed.customChimeTitle,
                    githubRepo = parsed.githubRepo
                )
            )
        }
    }

    private fun inspectZipBytes(bytes: ByteArray): Result<ParsedBackupArchive> {
        return runCatching {
            val entries = linkedMapOf<String, String>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normalizedName = entry.name.substringAfterLast('/').lowercase()
                        if (normalizedName.endsWith(".json")) {
                            entries[normalizedName] = zis.readBytes().toString(Charsets.UTF_8)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (entries.isEmpty()) {
                throw IllegalArgumentException("This ZIP file does not contain any Period Timer backup data.")
            }

            val manifest = entries[FILE_MANIFEST]?.let { runCatching { manifestAdapter.fromJson(it) }.getOrNull() }
            val bells = entries[FILE_BELLS]?.let { bellsAdapter.fromJson(it) }?.takeIf { it.bells.isNotEmpty() }
            val timetable = entries[FILE_TIMETABLE]?.let { timetableAdapter.fromJson(it) }?.takeIf { it.tt.isNotEmpty() }
            val notes = entries[FILE_NOTES]?.let { notesAdapter.fromJson(it) }
            val holidaysSettings = entries[FILE_HOLIDAYS_SETTINGS]?.let { holidaysSettingsAdapter.fromJson(it) }

            // Fallback: if ZIP contains a single legacy AppData JSON file
            if (bells == null && timetable == null && notes == null && holidaysSettings == null) {
                val fallbackJson = entries.values.firstOrNull { it.contains("\"bells\"") || it.contains("\"tt\"") }
                if (fallbackJson != null) {
                    return inspectLegacyJsonText(fallbackJson).map { it.copy(sourceFormatLabel = "ZIP (Legacy JSON)") }
                }
                throw IllegalArgumentException("No valid Period Timer backup modules were found inside this ZIP.")
            }

            ParsedBackupArchive(
                sourceFormatLabel = "Modular ZIP Backup",
                exportedDate = manifest?.exportedDate?.takeIf { it.isNotBlank() },
                teacherName = manifest?.teacherName?.takeIf { it.isNotBlank() }
                    ?: timetable?.teacher?.takeIf { it.isNotBlank() },
                bellsPayload = bells,
                timetablePayload = timetable,
                notesPayload = notes,
                holidaysSettingsPayload = holidaysSettings
            )
        }
    }

    /**
     * Applies ONLY the user-selected modules from a parsed backup archive onto [current] AppData.
     * Unchecked modules remain completely untouched.
     */
    fun applySelectiveImport(
        current: AppData,
        archive: ParsedBackupArchive,
        selectedModules: Set<BackupModule>,
        notesImportMode: NotesImportMode = NotesImportMode.MERGE
    ): AppData {
        var next = current

        if (BackupModule.BELL_TIMINGS in selectedModules) {
            archive.bellsPayload?.let { p ->
                val resolvedActive = p.activeProfile?.takeIf { p.prof.containsKey(it) }
                next = next.copy(
                    bells = if (p.bells.isNotEmpty()) p.bells.sortedBy { it.s } else next.bells,
                    prof = p.prof,
                    activeProfile = resolvedActive,
                    sched = p.sched
                )
            }
        }

        if (BackupModule.TIMETABLE in selectedModules) {
            archive.timetablePayload?.let { p ->
                val resolvedTt = if (p.tt.isNotEmpty()) p.tt else next.tt
                next = next.copy(
                    tt = resolvedTt,
                    baseTt = if (p.tt.isNotEmpty()) p.tt else next.baseTt,
                    teacher = p.teacher.ifBlank { next.teacher },
                    ov = p.ov
                )
            }
        }

        if (BackupModule.NOTES in selectedModules) {
            archive.notesPayload?.let { p ->
                if (notesImportMode == NotesImportMode.REPLACE) {
                    next = next.copy(
                        tp = p.tp,
                        pn = p.pn,
                        hiddenNoteGrades = p.hiddenNoteGrades,
                        hiddenNoteSections = p.hiddenNoteSections,
                        hiddenNoteSubjects = p.hiddenNoteSubjects,
                        hiddenNoteKeys = p.hiddenNoteKeys,
                        syllabus = p.syllabus
                    )
                } else {
                    // MERGE: keep existing notes and append non-duplicate entries from backup
                    val mergedTp = next.tp.toMutableMap()
                    p.tp.forEach { (rawKey, incomingEntries) ->
                        val normKey = ScheduleEngine.classKey(rawKey).ifEmpty { rawKey }
                        val existingList = mergedTp[normKey].orEmpty()
                        val existingSignatures = existingList
                            .map { "${it.d.trim().lowercase()}|${it.t.trim().lowercase()}" }
                            .toMutableSet()
                        val combined = existingList.toMutableList()
                        incomingEntries.forEach { entry ->
                            val sig = "${entry.d.trim().lowercase()}|${entry.t.trim().lowercase()}"
                            if (existingSignatures.add(sig)) {
                                combined.add(entry)
                            }
                        }
                        if (combined.isNotEmpty()) {
                            mergedTp[normKey] = combined.take(30)
                        }
                    }
                    val mergedPn = next.pn.toMutableMap().apply {
                        p.pn.forEach { (k, v) -> putIfAbsent(k, v) }
                    }
                    val mergedSyllabusByKey = linkedMapOf<String, SyllabusSubjectTrack>()
                    next.syllabus.forEach { mergedSyllabusByKey[it.trackKey] = it }
                    p.syllabus.forEach { incoming ->
                        if (!mergedSyllabusByKey.containsKey(incoming.trackKey)) {
                            mergedSyllabusByKey[incoming.trackKey] = incoming
                        }
                    }
                    next = next.copy(
                        tp = mergedTp,
                        pn = mergedPn,
                        hiddenNoteGrades = (next.hiddenNoteGrades + p.hiddenNoteGrades).distinct(),
                        hiddenNoteSections = (next.hiddenNoteSections + p.hiddenNoteSections).distinct(),
                        hiddenNoteSubjects = (next.hiddenNoteSubjects + p.hiddenNoteSubjects).distinct(),
                        hiddenNoteKeys = (next.hiddenNoteKeys + p.hiddenNoteKeys).distinct(),
                        syllabus = mergedSyllabusByKey.values.toList()
                    )
                }
            }
        }

        if (BackupModule.HOLIDAYS_SETTINGS in selectedModules) {
            archive.holidaysSettingsPayload?.let { p ->
                next = next.copy(
                    hr = p.hr.sortedBy { it.a },
                    hol = p.hol,
                    theme = p.theme,
                    lead = p.lead,
                    notif = p.notif,
                    h24 = p.h24,
                    snd = p.snd,
                    ongoing = p.ongoing,
                    ongoingSchoolHoursOnly = p.ongoingSchoolHoursOnly,
                    deskLock = p.deskLock,
                    labFreeEnabled = p.labFreeEnabled,
                    labFreeRule = p.labFreeRule,
                    labTeacherName = p.labTeacherName,
                    labTeacherTt = p.labTeacherTt,
                    voiceAnnounce = p.voiceAnnounce,
                    chimeStyle = p.chimeStyle,
                    customChimeUri = p.customChimeUri,
                    customChimeTitle = p.customChimeTitle,
                    githubRepo = p.githubRepo
                )
            }
        }

        return next
    }

    private fun writeUtf8Entry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }
}
