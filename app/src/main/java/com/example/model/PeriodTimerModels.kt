package com.example.model

/**
 * Single bell slot in a daily schedule.
 * @param n Display name (e.g., "Morning assembly", "I", "Recess / Lunch")
 * @param t Slot type: "p" (period), "r" (recess), "a" (assembly), "d" (reading)
 * @param k Period index 0..7 when t == "p", otherwise null
 * @param s Start time in minutes since midnight
 * @param e End time in minutes since midnight
 */
data class BellSlot(
    val n: String,
    val t: String,
    val k: Int? = null,
    val s: Int,
    val e: Int
)

/**
 * Inclusive holiday date range (YYYY-MM-DD).
 */
data class HolidayRange(
    val a: String,
    val b: String,
    val n: String
)

/**
 * Topic covered entry for a specific class key.
 * @param d Short date display string (e.g., "27/11")
 * @param t Topic description
 */
data class TopicEntry(
    val d: String,
    val t: String
)

/**
 * Single chapter/unit inside a grade+subject syllabus track, with section-level completion tracking.
 */
data class SyllabusChapter(
    val id: String,
    val title: String,
    val completedSections: List<String> = emptyList()
)

/**
 * Syllabus & chapter sync track comparing parallel sections (e.g., 5A vs 5B) for one grade + subject.
 */
data class SyllabusSubjectTrack(
    val trackKey: String,
    val grade: String,
    val subject: String,
    val sections: List<String> = emptyList(),
    val chapters: List<SyllabusChapter> = emptyList()
)

/**
 * Canonical offline document persisted in DataStore and exported/imported verbatim as JSON backup.
 */
data class AppData(
    val bells: List<BellSlot> = DefaultSeedData.defaultBells(),
    val tt: Map<String, List<String>> = DefaultSeedData.defaultTimetable(),
    val teacher: String = "",
    val theme: String = "auto", // "auto", "light", "dark"
    val lead: Int = 5, // 0, 2, 5, 10 minutes before period ends
    val notif: Boolean = true,
    val ov: Map<String, Map<String, String>> = emptyMap(),
    val hol: Map<String, Boolean> = emptyMap(),
    val sched: Map<String, String> = emptyMap(),
    val prof: Map<String, List<BellSlot>> = DefaultSeedData.defaultProfiles(),
    val activeProfile: String? = null, // When set, applies to all dates without a per-date sched override
    val hr: List<HolidayRange> = emptyList(),
    val pn: Map<String, String> = emptyMap(),
    val tp: Map<String, List<TopicEntry>> = emptyMap(),
    val h24: Boolean = false,
    val snd: Boolean = false,
    val ongoing: Boolean = true,
    val deskLock: Boolean = true,
    val mutedDate: String? = null,
    val hiddenNoteGrades: List<String> = emptyList(),
    val hiddenNoteSections: List<String> = emptyList(),
    val hiddenNoteSubjects: List<String> = emptyList(),
    val hiddenNoteKeys: List<String> = emptyList(),
    val labFreeEnabled: Boolean = false,
    val labFreeRule: String = "free_or_non_computer", // "free_only" or "free_or_non_computer"
    val labTeacherName: String = "",
    val labTeacherTt: Map<String, List<String>> = emptyMap(),
    val voiceAnnounce: Boolean = false,
    val chimeStyle: String = "default", // "default", "school_bell", "soft_chime", "double_tone", "custom"
    val customChimeUri: String = "",
    val customChimeTitle: String = "",
    val githubRepo: String = DefaultSeedData.DEFAULT_GITHUB_REPO,
    val autoCheckUpdates: Boolean = true,
    val ignoredUpdateTag: String = "",
    val syllabus: List<SyllabusSubjectTrack> = emptyList(),
    val snackBreakEnabled: Boolean = false,
    val baseTt: Map<String, List<String>> = emptyMap(),
    val ongoingSchoolHoursOnly: Boolean = true
)

object SlotType {
    const val PERIOD = "p"
    const val RECESS = "r"
    const val ASSEMBLY = "a"
    const val READING = "d"
}

object DefaultSeedData {
    val ROMAN_PERIODS = listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII")
    const val WINTER_PRESET_NAME = "Winter (9:40 AM)"
    const val DEFAULT_GITHUB_REPO = "andysavegames/Periods-Tracker"

    fun defaultBells(): List<BellSlot> = listOf(
        BellSlot(n = "Morning assembly", t = SlotType.ASSEMBLY, k = null, s = 7 * 60 + 30, e = 7 * 60 + 50),
        BellSlot(n = "I", t = SlotType.PERIOD, k = 0, s = 7 * 60 + 50, e = 8 * 60 + 30),
        BellSlot(n = "II", t = SlotType.PERIOD, k = 1, s = 8 * 60 + 30, e = 9 * 60 + 10),
        BellSlot(n = "III", t = SlotType.PERIOD, k = 2, s = 9 * 60 + 10, e = 9 * 60 + 50),
        BellSlot(n = "IV", t = SlotType.PERIOD, k = 3, s = 9 * 60 + 50, e = 10 * 60 + 30),
        BellSlot(n = "Recess / Lunch", t = SlotType.RECESS, k = null, s = 10 * 60 + 30, e = 11 * 60 + 0),
        BellSlot(n = "V", t = SlotType.PERIOD, k = 4, s = 11 * 60 + 0, e = 11 * 60 + 35),
        BellSlot(n = "VI", t = SlotType.PERIOD, k = 5, s = 11 * 60 + 35, e = 12 * 60 + 10),
        BellSlot(n = "VII", t = SlotType.PERIOD, k = 6, s = 12 * 60 + 10, e = 12 * 60 + 45),
        BellSlot(n = "VIII", t = SlotType.PERIOD, k = 7, s = 12 * 60 + 45, e = 13 * 60 + 20),
        BellSlot(n = "Reading time", t = SlotType.READING, k = null, s = 13 * 60 + 20, e = 13 * 60 + 40)
    )

    /**
     * Winter bell timings (W.E.F. 2 Dec 2026): 09:40 AM Morning assembly through 03:40 PM Reading time.
     */
    fun winterBells(): List<BellSlot> = listOf(
        BellSlot(n = "Morning assembly", t = SlotType.ASSEMBLY, k = null, s = 9 * 60 + 40, e = 10 * 60 + 0),
        BellSlot(n = "I", t = SlotType.PERIOD, k = 0, s = 10 * 60 + 0, e = 10 * 60 + 40),
        BellSlot(n = "II", t = SlotType.PERIOD, k = 1, s = 10 * 60 + 40, e = 11 * 60 + 20),
        BellSlot(n = "III", t = SlotType.PERIOD, k = 2, s = 11 * 60 + 20, e = 11 * 60 + 55),
        BellSlot(n = "IV", t = SlotType.PERIOD, k = 3, s = 11 * 60 + 55, e = 12 * 60 + 30),
        BellSlot(n = "Recess / Lunch", t = SlotType.RECESS, k = null, s = 12 * 60 + 30, e = 13 * 60 + 0),
        BellSlot(n = "V", t = SlotType.PERIOD, k = 4, s = 13 * 60 + 0, e = 13 * 60 + 35),
        BellSlot(n = "VI", t = SlotType.PERIOD, k = 5, s = 13 * 60 + 35, e = 14 * 60 + 10),
        BellSlot(n = "VII", t = SlotType.PERIOD, k = 6, s = 14 * 60 + 10, e = 14 * 60 + 45),
        BellSlot(n = "VIII", t = SlotType.PERIOD, k = 7, s = 14 * 60 + 45, e = 15 * 60 + 20),
        BellSlot(n = "Reading time", t = SlotType.READING, k = null, s = 15 * 60 + 20, e = 15 * 60 + 40)
    )

    fun defaultProfiles(): Map<String, List<BellSlot>> = mapOf(
        WINTER_PRESET_NAME to winterBells()
    )

    fun defaultTimetable(): Map<String, List<String>> = mapOf(
        "1" to listOf("", "COMPUTER 5A", "ART 2B", "COMPUTER 3A", "", "COMPUTER 4A", "ART 1B", "LIBRARY 5A"),
        "2" to listOf("COMPUTER 3B", "COMPUTER 4B", "LIBRARY 5B", "COMPUTER 5B", "", "ART 2B", "", "VE 6A"),
        "3" to listOf("COMPUTER 3B", "COMPUTER 5A", "", "LIBRARY 3B", "ART 3A", "LIBRARY 5A", "ART 4B", ""),
        "4" to listOf("", "ART 1A", "COMPUTER 5B", "", "LIBRARY 1B", "COMPUTER 4B", "ART 2A", "VE 6B"),
        "5" to listOf("", "LIBRARY 3A", "ART 1A", "", "ART 1B", "COMPUTER 4A", "GAMES 3A", ""),
        "6" to listOf("CLA 3A", "", "LIBRARY 1B", "COMPUTER 3A", "ART 3A", "ART 4A", "", "LIBRARY 1A")
    )

    fun createDefaultAppData(keepTheme: String = "auto"): AppData = AppData(
        bells = defaultBells(),
        tt = defaultTimetable(),
        baseTt = defaultTimetable(),
        prof = defaultProfiles(),
        activeProfile = null,
        teacher = "",
        theme = keepTheme,
        lead = 5,
        notif = true,
        h24 = false,
        snd = false,
        ongoing = true,
        ongoingSchoolHoursOnly = true,
        deskLock = true
    )
}
