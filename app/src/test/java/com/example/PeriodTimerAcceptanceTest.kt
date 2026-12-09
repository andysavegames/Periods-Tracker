package com.example

import com.example.alerts.BellAudioAnnouncer
import com.example.alerts.BellChimeStyle
import com.example.alerts.NotificationHelper
import com.example.data.AutoBackupConfig
import com.example.data.AutoBackupFrequency
import com.example.data.AutoBackupRecord
import com.example.data.AutoBackupStore
import com.example.data.NotesDraftStore
import com.example.data.NotesDraftStoreState
import com.example.data.RecoverableNotesDraft
import com.example.data.TimetableRepository
import com.example.domain.AlarmSyncFingerprint
import com.example.domain.ApkUpdateDownloader
import com.example.domain.BackupModule
import com.example.domain.BellNoticeParser
import com.example.domain.ComputerLabComparator
import com.example.domain.ComputerLabLiveStatus
import com.example.domain.ExportableClassNotes
import com.example.domain.ExportableDayReminder
import com.example.domain.GeminiVisionScanner
import com.example.domain.GitHubUpdateChecker
import com.example.domain.HeroStyle
import com.example.domain.LabFreeRule
import com.example.domain.LiveSchedulePhase
import com.example.domain.ModularBackupArchiver
import com.example.domain.MonthlyCalendarBuilder
import com.example.domain.NotesExporter
import com.example.domain.NotesHierarchyBuilder
import com.example.domain.NotesImportMode
import com.example.domain.NotesPdfAndZipExporter
import com.example.domain.OcrBoxPiece
import com.example.domain.OcrTextPiece
import com.example.domain.OnboardingStep
import com.example.domain.OnboardingValidator
import com.example.domain.OnboardingWizardState
import com.example.domain.DetectedTableGrid
import com.example.domain.SavedNotesFilter
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImporter
import com.example.domain.SyllabusSyncEngine
import com.example.domain.TableGridDetector
import com.example.domain.TimetableGridParser
import com.example.domain.UpdateChannel
import com.example.domain.UpdateCheckResult
import com.example.domain.UpdateDownloadState
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.SlotType
import com.example.model.DefaultSeedData
import com.example.model.HolidayRange
import com.example.model.TopicEntry
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Verifies all acceptance criteria from Section 13 of the Period Timer build brief.
 */
class PeriodTimerAcceptanceTest {

    private val defaultData = DefaultSeedData.createDefaultAppData()

    @Test
    fun check1_monday1120_isFreePeriod_upNextPeriodVI_computer4A() {
        // 2026-11-30 is a Monday
        val monday1120 = LocalDateTime.of(2026, 11, 30, 11, 20, 0)
        val state = ScheduleEngine.evaluateLiveState(defaultData, monday1120)

        assertEquals(HeroStyle.TEAL_RELAXED, state.heroStyle)
        val phase = state.phase as LiveSchedulePhase.InSlot
        assertEquals("Period V", phase.slotDisplayName)
        assertTrue(phase.parsedPeriod!!.isFree)
        assertEquals(15 * 60L, phase.remainingSeconds) // 11:20 -> 11:35 = 15 min
        assertEquals("15:00", ScheduleEngine.formatCountdown(phase.remainingSeconds))

        val upNext = state.upNext
        assertNotNull(upNext)
        assertEquals("Period VI", upNext!!.slotDisplayName)
        assertEquals("COMPUTER 4A", upNext.parsedPeriod?.raw)
        assertEquals("COMPUTER", upNext.parsedPeriod?.subject)
        assertEquals("4A", upNext.parsedPeriod?.className)
    }

    @Test
    fun check2_weekday1045_isRecessLunch_countdownTo1100_upNextNextPeriod() {
        // 2026-12-01 is a Tuesday
        val tue1045 = LocalDateTime.of(2026, 12, 1, 10, 45, 0)
        val state = ScheduleEngine.evaluateLiveState(defaultData, tue1045)

        assertEquals(HeroStyle.TEAL_RELAXED, state.heroStyle)
        val phase = state.phase as LiveSchedulePhase.InSlot
        assertEquals("Recess / Lunch", phase.slotDisplayName)
        assertEquals(15 * 60L, phase.remainingSeconds) // 10:45 -> 11:00

        val upNext = state.upNext
        assertNotNull(upNext)
        assertEquals("Period V", upNext!!.slotDisplayName)
        // Tuesday Period V is free, so nextClassAfterSlot should point to Period VI (ART 2B)
        assertTrue(upNext.isNonClassSlot)
        assertEquals("ART 2B", upNext.nextClassAfterSlot?.parsed?.raw)
    }

    @Test
    fun check3_after1340_schoolOver_andSaturdayEveningPointsToMonday() {
        // Tuesday 13:45 -> Tomorrow (Wednesday) first class is COMPUTER 3B at 7:50 AM
        val tue1345 = LocalDateTime.of(2026, 12, 1, 13, 45, 0)
        val tueState = ScheduleEngine.evaluateLiveState(defaultData, tue1345)
        val tuePhase = tueState.phase as LiveSchedulePhase.SchoolOver
        val tueNext = tuePhase.nextSchoolDay
        assertNotNull(tueNext)
        assertEquals("Tomorrow", tueNext!!.dayLabel)
        assertEquals("COMPUTER 3B", tueNext.rawText)

        // Saturday 2026-11-28 at 13:45 -> skips Sunday, points to Monday's first class (COMPUTER 5A at 8:30 AM)
        val sat1345 = LocalDateTime.of(2026, 11, 28, 13, 45, 0)
        val satState = ScheduleEngine.evaluateLiveState(defaultData, sat1345)
        val satPhase = satState.phase as LiveSchedulePhase.SchoolOver
        val satNext = satPhase.nextSchoolDay
        assertNotNull(satNext)
        assertEquals("Monday", satNext!!.dayLabel)
        assertEquals("COMPUTER 5A", satNext.rawText)
        assertEquals("Monday: COMPUTER 5A at 8:30 AM", satNext.formattedSummary)
    }

    @Test
    fun check4_saturdayPeriodI_showsCLA_class3A() {
        // 2026-11-28 is a Saturday; Period I is 07:50..08:30
        val sat0800 = LocalDateTime.of(2026, 11, 28, 8, 0, 0)
        val state = ScheduleEngine.evaluateLiveState(defaultData, sat0800)

        assertEquals(HeroStyle.NAVY_CLASS, state.heroStyle)
        val phase = state.phase as LiveSchedulePhase.InSlot
        assertTrue(phase.isActiveClass)
        assertEquals("CLA", phase.parsedPeriod?.subject)
        assertEquals("3A", phase.parsedPeriod?.className)
    }

    @Test
    fun check5_permanentVsOneDayEditOnTuesdayPeriodII() {
        val tue1 = LocalDate.of(2026, 12, 1) // Tuesday
        val tue2 = LocalDate.of(2026, 12, 8) // Next Tuesday

        // One-day edit on Dec 1 only
        val oneDayData = defaultData.copy(
            ov = mapOf("2026-12-01" to mapOf("1" to "SCIENCE 5A"))
        )
        assertEquals("SCIENCE 5A", ScheduleEngine.effectivePeriodText(oneDayData, tue1, 1))
        assertEquals("COMPUTER 4B", ScheduleEngine.effectivePeriodText(oneDayData, tue2, 1))

        // Permanent edit on Tuesday period II (index 1)
        val updatedTueRow = defaultData.tt["2"]!!.toMutableList().apply { set(1, "MATH 6A") }
        val permData = defaultData.copy(tt = defaultData.tt + ("2" to updatedTueRow))
        assertEquals("MATH 6A", ScheduleEngine.effectivePeriodText(permData, tue1, 1))
        assertEquals("MATH 6A", ScheduleEngine.effectivePeriodText(permData, tue2, 1))
    }

    @Test
    fun check6_holidayRangeNov10To14_makesFiveDaysNoSchoolAndRemovesAlerts() {
        val withHoliday = defaultData.copy(
            hr = listOf(HolidayRange(a = "2026-11-10", b = "2026-11-14", n = "Diwali break"))
        )
        for (day in 10..14) {
            val d = LocalDate.of(2026, 11, day)
            val (noSchool, reason) = ScheduleEngine.isNoSchool(withHoliday, d)
            assertTrue("Day $day should be no school", noSchool)
            assertEquals("Diwali break", reason)
        }
        // Nov 9 and Nov 16 (Monday) are school days
        assertFalse(ScheduleEngine.isNoSchool(withHoliday, LocalDate.of(2026, 11, 9)).first)
        assertFalse(ScheduleEngine.isNoSchool(withHoliday, LocalDate.of(2026, 11, 16)).first)

        // Alerts scheduled from Nov 10..14 must be completely empty for those dates
        val alerts = ScheduleEngine.computeScheduledAlerts(
            data = withHoliday,
            startDate = LocalDate.of(2026, 11, 10),
            days = 5,
            now = LocalDateTime.of(2026, 11, 10, 6, 0)
        )
        assertTrue(alerts.isEmpty())
    }

    @Test
    fun check7_examDayScheduleAssignedToDateChangesOnlyThatDate() {
        val examBells = defaultData.bells.map { slot ->
            if (slot.k == 1) slot.copy(e = 9 * 60 + 25) else slot // Period II ends at 09:25
        }
        val withExam = defaultData.copy(
            prof = mapOf("Exam day" to examBells),
            sched = mapOf("2026-12-01" to "Exam day")
        )
        val dec1P2 = ScheduleEngine.effectiveBellsForDate(withExam, LocalDate.of(2026, 12, 1)).first { it.k == 1 }
        val dec2P2 = ScheduleEngine.effectiveBellsForDate(withExam, LocalDate.of(2026, 12, 2)).first { it.k == 1 }

        assertEquals(9 * 60 + 25, dec1P2.e)
        assertEquals(9 * 60 + 10, dec2P2.e)
    }

    @Test
    fun check9_24hClock_csvAndXlsxImport_andJsonBackupRoundtrip() {
        // 24-hour clock formatting
        assertEquals("13:20", ScheduleEngine.formatMinutesClock(13 * 60 + 20, use24h = true))
        assertEquals("1:20 PM", ScheduleEngine.formatMinutesClock(13 * 60 + 20, use24h = false))

        // CSV import with timetable grid, Period | 07:50AM | TO | 08:30AM bell table, and Teacher name
        val csv = """
            Teacher: Badrinath Choudhary
            Teacher's arrival, 07:15AM
            Day,I,II,III,IV,V,VI,VII,VIII
            Monday,,COMPUTER 5A,ART 2B,COMPUTER 3A,,COMPUTER 4A,ART 1B,LIBRARY 5A
            Tuesday,COMPUTER 3B,COMPUTER 4B,LIBRARY 5B,COMPUTER 5B,,ART 2B,,VE 6A
            
            Bell Schedule
            Morning assembly,07:30AM,TO,07:50AM
            Period I,07:50AM,TO,08:30AM
            Period II,08:30AM,TO,09:10AM
            Recess / Lunch,10:30AM,TO,11:00AM
            Period VIII,12:45,TO,01:20
        """.trimIndent()

        val csvResult = SpreadsheetImporter.importFromStream(
            ByteArrayInputStream(csv.toByteArray(Charsets.UTF_8)),
            "school_schedule.csv"
        )
        assertTrue(csvResult.success)
        assertEquals("Badrinath Choudhary", csvResult.teacherName)
        assertEquals(2, csvResult.daysLoaded)
        assertEquals(5, csvResult.slotsLoaded)
        assertEquals("COMPUTER 5A", csvResult.timetable!!["1"]!![1])
        // Check rule: time with no AM/PM and hour < 7 means PM (01:20 -> 13:20 = 800 min)
        val period8 = csvResult.bells!!.first { it.k == 7 }
        assertEquals(12 * 60 + 45, period8.s)
        assertEquals(13 * 60 + 20, period8.e)

        // Minimal valid .xlsx ZIP test (inline strings + Excel serial time 0.32638889 = 07:50)
        val xlsxBytes = buildMinimalXlsx(
            listOf(
                listOf("Teacher: Anita Sharma"),
                listOf("Day", "I", "II", "III", "IV"),
                listOf("Mon", "MATH 5A", "", "SCIENCE 4B", "ENGLISH 3A"),
                listOf("Morning assembly", "07:30AM", "TO", "07:50AM"),
                listOf("Period I", "0.32638889", "TO", "08:30AM"),
                listOf("Period II", "08:30AM", "TO", "09:10AM"),
                listOf("Recess", "10:30AM", "TO", "11:00AM")
            )
        )
        val xlsxResult = SpreadsheetImporter.importFromStream(ByteArrayInputStream(xlsxBytes), "timetable.xlsx")
        assertTrue(xlsxResult.success)
        assertEquals("Anita Sharma", xlsxResult.teacherName)
        assertEquals(1, xlsxResult.daysLoaded)
        assertEquals(4, xlsxResult.slotsLoaded)
        assertEquals("MATH 5A", xlsxResult.timetable!!["1"]!![0])
        assertEquals(7 * 60 + 50, xlsxResult.bells!!.first { it.k == 0 }.s)

        // JSON Backup roundtrip via Moshi (including minimal Section 10 JSON without newer optional keys)
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(AppData::class.java)
        val modified = defaultData.copy(teacher = "Badrinath", h24 = true, theme = "dark")
        val json = adapter.toJson(modified)
        val restored = adapter.fromJson(json)
        assertNotNull(restored)
        assertEquals("Badrinath", restored!!.teacher)
        assertTrue(restored.h24)
        assertEquals("dark", restored.theme)
        assertEquals(defaultData.bells.size, restored.bells.size)

        val minimalBriefJson = """
            {"bells":[{"n":"I","t":"p","k":0,"s":470,"e":510}],"tt":{"1":["","COMPUTER 5A","","","","","",""]},"teacher":"","theme":"auto","lead":5,"notif":true,"ov":{},"hol":{},"sched":{},"prof":{},"hr":[],"pn":{},"tp":{},"h24":false,"snd":false}
        """.trimIndent()
        val fromMinimal = adapter.fromJson(minimalBriefJson)
        assertNotNull(fromMinimal)
        assertEquals("COMPUTER 5A", fromMinimal!!.tt["1"]!![1])
        assertTrue(fromMinimal.ongoing)
        assertTrue(fromMinimal.deskLock)
    }

    @Test
    fun check10_bellNoticeParser_parsesKvChirimiriTextAndScrambledOcrTable() {
        val rawNotice = """
            KENDRIYA VIDYALAYA SECL CHIRIMIRI
            BELL TIMING(W.E.F. 2 DEC 2026)
            TEACHER'S ARRIVAL : 09:20 AM
            STUDENT'S ARRIVAL : 09:30 AM
            MORNING ASSEMBLY : 09:40 AM TO 10:00 AM (20 min)
            PERIOD   TIMING
            I        10:00 AM TO 10:40 AM (40 min)
            II       10:40 AM TO 11:20 AM (40 min)
            III      11:20 AM TO 11:55 AM (35 min)
            IV       11:55 AM TO 12:30 PM (35 min)
            RECESS   12:30 PM TO 01:00 PM (30 min)
            V        01:00 PM TO 01:35 PM (35 min)
            VI       01:35 PM TO 02:10 PM (35 min)
            VII      02:10 PM TO 02:45 PM (35 min)
            VIII     02:45 PM TO 03:20 PM (35 min)
            READING TIME: 03:20PM TO 03:40PM (20 min)
        """.trimIndent()

        val textResult = BellNoticeParser.parseRawText(rawNotice)
        assertTrue(textResult.success)
        assertEquals(11, textResult.slots.size)
        assertEquals(9 * 60 + 40, textResult.slots.first().s)
        assertEquals(15 * 60 + 40, textResult.slots.last().e)
        assertTrue(textResult.suggestedPresetName.contains("2 Dec", ignoreCase = true))

        // Simulate multi-column OCR fragments arriving out of order with OCR quirks ("l", "ll", "Vll", "Vlll")
        val ocrPieces = listOf(
            // Column 2 (start times) emitted before Column 1 (period labels)
            OcrTextPiece("10:00 AM", left = 200, top = 200, bottom = 224),
            OcrTextPiece("10:40 AM", left = 200, top = 240, bottom = 264),
            OcrTextPiece("11:20 AM", left = 200, top = 280, bottom = 304),
            OcrTextPiece("11:55 AM", left = 200, top = 320, bottom = 344),
            OcrTextPiece("12:30 PM", left = 200, top = 360, bottom = 384),
            OcrTextPiece("02:10 PM", left = 200, top = 480, bottom = 504),
            OcrTextPiece("02:45 PM", left = 200, top = 520, bottom = 544),
            // Column 1 (labels with OCR typos)
            OcrTextPiece("l", left = 30, top = 201, bottom = 223),
            OcrTextPiece("ll", left = 30, top = 241, bottom = 263),
            OcrTextPiece("III", left = 30, top = 281, bottom = 303),
            OcrTextPiece("IV", left = 30, top = 321, bottom = 343),
            OcrTextPiece("RECESS", left = 20, top = 360, bottom = 384),
            OcrTextPiece("Vll", left = 30, top = 480, bottom = 504),
            OcrTextPiece("Vlll", left = 30, top = 520, bottom = 544),
            // Column 3 (TO + end times)
            OcrTextPiece("TO 10:40 AM (40 min)", left = 400, top = 200, bottom = 224),
            OcrTextPiece("TO 11:20 AM (40 min)", left = 400, top = 240, bottom = 264),
            OcrTextPiece("TO 11:55 AM (35 min)", left = 400, top = 280, bottom = 304),
            OcrTextPiece("TO 12:30 PM (35 min)", left = 400, top = 320, bottom = 344),
            OcrTextPiece("TO 01:00 PM (30 min)", left = 400, top = 360, bottom = 384),
            OcrTextPiece("TO 02:45 PM (35 min)", left = 400, top = 480, bottom = 504),
            OcrTextPiece("TO 03:20 PM (35 min)", left = 400, top = 520, bottom = 544)
        )
        val ocrResult = BellNoticeParser.parseOcrPieces(ocrPieces)
        assertTrue(ocrResult.success)
        assertEquals(7, ocrResult.slots.size)
        assertEquals(0, ocrResult.slots[0].k)
        assertEquals(1, ocrResult.slots[1].k)
        assertEquals(6, ocrResult.slots[5].k)
        assertEquals(7, ocrResult.slots[6].k)
        assertEquals(15 * 60 + 20, ocrResult.slots[6].e)
    }

    @Test
    fun check11_shiftAndAutoChain_activeWinterPreset_andClearNextClassAlerts() {
        // Preloaded Winter (9:40 AM) preset exists in default data and matches Dec 2 notice
        val winter = defaultData.prof[DefaultSeedData.WINTER_PRESET_NAME]
        assertNotNull(winter)
        assertEquals(11, winter!!.size)
        assertEquals(9 * 60 + 40, winter.first().s)
        assertEquals(15 * 60 + 40, winter.last().e)

        // Activating Winter preset applies globally while date override still takes precedence
        val examBells = defaultData.bells.map { if (it.k == 0) it.copy(e = 8 * 60 + 45) else it }
        val activeWinterData = defaultData.copy(
            activeProfile = DefaultSeedData.WINTER_PRESET_NAME,
            prof = defaultData.prof + ("Exam day" to examBells),
            sched = mapOf("2026-12-03" to "Exam day")
        )
        // Dec 2 uses global active Winter (Period I starts 10:00 AM = 600 min)
        val dec2P1 = ScheduleEngine.effectiveBellsForDate(activeWinterData, LocalDate.of(2026, 12, 2)).first { it.k == 0 }
        assertEquals(10 * 60, dec2P1.s)
        // Dec 3 overrides with Exam day (Period I ends 8:45 AM = 525 min)
        val dec3P1 = ScheduleEngine.effectiveBellsForDate(activeWinterData, LocalDate.of(2026, 12, 3)).first { it.k == 0 }
        assertEquals(8 * 60 + 45, dec3P1.e)

        // Shift first start from 7:30 AM to 9:40 AM (+130 min)
        val shifted = BellNoticeParser.shiftToFirstStart(defaultData.bells, 9 * 60 + 40).getOrThrow()
        assertEquals(9 * 60 + 40, shifted.first().s)
        assertEquals(10 * 60 + 0, shifted[1].s) // Period I starts at 10:00 AM

        // Auto-chain Period III duration from 40m -> 35m ripples Period IV and Recess smoothly
        val chained = BellNoticeParser.updateSlotDuration(shifted, index = 3, durationMinutes = 35, autoChain = true).getOrThrow()
        assertEquals(35, chained[3].e - chained[3].s)
        assertEquals(chained[3].e, chained[4].s)
        assertEquals(chained[4].e, chained[5].s)

        // Pre-end warning alert clearly formats GO TO destination period and class
        val alerts = ScheduleEngine.computeScheduledAlerts(
            data = defaultData,
            startDate = LocalDate.of(2026, 11, 30), // Monday
            days = 1,
            now = LocalDateTime.of(2026, 11, 30, 8, 20)
        )
        val p2Warning = alerts.firstOrNull { it.title.contains("P2") && it.title.contains("5 min left") }
        assertNotNull(p2Warning)
        assertTrue(p2Warning!!.body.contains("GO TO: P3"))
        assertTrue(p2Warning.body.contains("Class 2B"))
    }

    @Test
    fun check12_timetableGridParser_reconstructsUprightRotatedOcrAndPastedText() {
        // Build 2D OCR bounding boxes matching the printed COMPUTER INSTRUCTOR sheet (with vertical LUNCH column)
        val colXs = mapOf(
            0 to 160, 1 to 260, 2 to 360, 3 to 460,
            // LUNCH column at x = 540
            4 to 620, 5 to 720, 6 to 820, 7 to 920
        )
        val rowYs = mapOf(1 to 200, 2 to 280, 3 to 360, 4 to 440, 5 to 520, 6 to 600)

        val pieces = mutableListOf<OcrBoxPiece>()
        // Header title
        pieces.add(OcrBoxPiece("COMPUTER INSTRUCTOR", left = 360, top = 40, right = 680, bottom = 72))
        // Table column headers
        pieces.add(OcrBoxPiece("DAY", left = 30, top = 115, right = 100, bottom = 140))
        listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII").forEachIndexed { idx, roman ->
            val cx = colXs[idx]!!
            pieces.add(OcrBoxPiece(roman, left = cx - 18, top = 115, right = cx + 18, bottom = 140))
        }
        // Vertical L U N C H letters between IV and V
        listOf("L", "U", "N", "C", "H").forEachIndexed { idx, ch ->
            val cy = 220 + idx * 80
            pieces.add(OcrBoxPiece(ch, left = 530, top = cy - 12, right = 550, bottom = cy + 12))
        }
        // Weekday labels + stacked two-line subject/class cells matching attached timetable
        val expectedRows = mapOf(
            1 to listOf("", "COMPUTER 5A", "ART 2B", "COMPUTER 3A", "", "COMPUTER 4A", "ART 1B", "LIBRARY 5A"),
            2 to listOf("COMPUTER 3B", "COMPUTER 4B", "LIBRARY 5B", "COMPUTER 5B", "", "ART 2B", "", "VE 6A"),
            3 to listOf("COMPUTER 3B", "COMPUTER 4A", "ART 2A", "LIBRARY 3B", "COMPUTER 4B", "", "GAMES 3A", ""),
            4 to listOf("", "ART 1A", "", "COMPUTER 5B", "COMPUTER 3A", "LIBRARY 4A", "", "VE 6B"),
            5 to listOf("", "COMPUTER 4B", "COMPUTER 5A", "COMPUTER 3B", "", "COMPUTER 5B", "", "GAMES 3A"),
            6 to listOf("CLA 3A", "COMPUTER 4A", "COMPUTER 5A", "", "COMPUTER 3A", "LIBRARY 4B", "GAMES 3B", "")
        )
        val dayNames = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")
        dayNames.forEachIndexed { idx, dayName ->
            val dayNum = idx + 1
            val cy = rowYs[dayNum]!!
            pieces.add(OcrBoxPiece(dayName, left = 20, top = cy - 12, right = 115, bottom = cy + 12))
            expectedRows[dayNum]!!.forEachIndexed { pIdx, cell ->
                if (cell.isNotEmpty()) {
                    val parts = cell.split(" ")
                    val cx = colXs[pIdx]!!
                    // Stacked 2-line print: subject on top line, class on bottom line
                    pieces.add(OcrBoxPiece(parts[0], left = cx - 38, top = cy - 20, right = cx + 38, bottom = cy - 2))
                    if (parts.size > 1) {
                        pieces.add(OcrBoxPiece(parts[1], left = cx - 18, top = cy + 4, right = cx + 18, bottom = cy + 22))
                    }
                }
            }
        }
        // Footer noise that must be ignored
        pieces.add(OcrBoxPiece("I/C TIME TABLE", left = 40, top = 700, right = 200, bottom = 725))
        pieces.add(OcrBoxPiece("PRINCIPAL", left = 800, top = 700, right = 940, bottom = 725))

        val expectedCount = expectedRows.values.sumOf { row -> row.count { it.isNotEmpty() } }

        // 1. Upright 0° scan
        val uprightRes = TimetableGridParser.parseOcrPieces(pieces)
        assertTrue(uprightRes.success)
        assertEquals(expectedCount, uprightRes.detectedClassCount)
        assertEquals("COMPUTER INSTRUCTOR", uprightRes.detectedHeaderTitle)
        for (d in 1..6) {
            assertEquals("Upright day $d mismatch", expectedRows[d], uprightRes.grid[d.toString()])
        }

        // 2. Sideways 90°-rotated photo scan (simulating portrait photo of landscape sheet)
        val maxY = pieces.maxOf { it.bottom }
        val rotated90 = pieces.map { p ->
            OcrBoxPiece(
                text = p.text,
                left = maxY - p.bottom,
                top = p.left,
                right = maxY - p.top,
                bottom = p.right
            )
        }
        val rotRes = TimetableGridParser.parseOcrPieces(rotated90)
        assertTrue(rotRes.success)
        assertEquals(expectedCount, rotRes.detectedClassCount)
        for (d in 1..6) {
            assertEquals("Rotated 90° day $d mismatch", expectedRows[d], rotRes.grid[d.toString()])
        }

        // 3. Pasted timetable text with LUNCH column
        val pasted = """
            DAY	I	II	III	IV	LUNCH	V	VI	VII	VIII
            Monday	-	COMPUTER 5A	ART 2B	COMPUTER 3A		-	COMPUTER 4A	ART 1B	LIBRARY 5A
            Saturday	CLA 3A	COMPUTER 4A	COMPUTER 5A	-		COMPUTER 3A	LIBRARY 4B	GAMES 3B	-
        """.trimIndent()
        val pastedRes = TimetableGridParser.parsePastedText(pasted)
        assertTrue(pastedRes.success)
        assertEquals("COMPUTER 5A", pastedRes.grid["1"]!![1])
        assertEquals("COMPUTER 4A", pastedRes.grid["1"]!![5])
        assertEquals("CLA 3A", pastedRes.grid["6"]!![0])
        assertEquals("GAMES 3B", pastedRes.grid["6"]!![6])
    }

    @Test
    fun check13_notesExporter_formatsFilteredAndSingleClassLogs() {
        val exportDate = LocalDate.of(2026, 12, 3)
        val groups = listOf(
            ExportableClassNotes(
                classKey = "COMPUTER 5A",
                subject = "COMPUTER",
                className = "5A",
                weekdayLabels = listOf("Mon", "Fri", "Sat"),
                topics = listOf(
                    TopicEntry(d = "03/12", t = "Scratch loops and events"),
                    TopicEntry(d = "29/11", t = "Intro to Scratch sprites")
                )
            )
        )
        val reminders = listOf(
            ExportableDayReminder(periodRoman = "II", periodText = "COMPUTER 5A", note = "Check lab PCs")
        )

        val fullText = NotesExporter.formatFilteredLog(
            teacherName = "Badrinath",
            exportDate = exportDate,
            filterLabel = "Today's classes",
            searchQuery = "",
            groups = groups,
            todayReminders = reminders
        )
        assertTrue(fullText.contains("Badrinath — Class Teaching Notes"))
        assertTrue(fullText.contains("CLASS 5A  •  COMPUTER"))
        assertTrue(fullText.contains("[Latest] Scratch loops and events"))
        assertTrue(fullText.contains("Period II  •  COMPUTER 5A: Check lab PCs"))

        val singleText = NotesExporter.formatSingleClassLog(
            teacherName = "Badrinath",
            exportDate = exportDate,
            group = groups.first()
        )
        assertTrue(singleText.contains("Class 5A  •  COMPUTER — Teaching Log"))
        assertTrue(singleText.contains("03/12  -  Scratch loops and events (Last taught)"))
        assertEquals("PeriodTimer_Notes_2026-12-03.txt", NotesExporter.suggestedFileName(exportDate))
        assertEquals("PeriodTimer_COMPUTER_5A_Notes_2026-12-03.txt", NotesExporter.suggestedFileName(exportDate, "COMPUTER 5A"))
    }

    @Test
    fun check14_notesHierarchy_savedOnlyGroupingAndHideUnhideFilters() {
        val monday = LocalDate.of(2026, 11, 30)

        // 1. When no notes are saved, NO class cards should appear, while timetable classes stay available for "+ Add note"
        val emptyState = NotesHierarchyBuilder.build(defaultData, monday)
        assertTrue(emptyState.gradeGroups.isEmpty())
        assertEquals(0, emptyState.totalSavedEntriesCount)
        assertTrue(emptyState.allTimetableClassKeys.contains("COMPUTER 5A"))

        // 2. Add notes for 5A (two subjects), 5B, and 2B -> should group naturally into Class 2 and Class 5 -> Section A / Section B
        val withNotes = defaultData.copy(
            tp = mapOf(
                "COMPUTER 5A" to listOf(TopicEntry("30/11", "Scratch loops")),
                "LIBRARY 5A" to listOf(TopicEntry("30/11", "Book review")),
                "COMPUTER 5B" to listOf(TopicEntry("29/11", "Word formatting")),
                "ART 2B" to listOf(TopicEntry("30/11", "Primary colors"))
            )
        )
        val built = NotesHierarchyBuilder.build(withNotes, monday)
        assertEquals(4, built.totalSavedEntriesCount)
        assertEquals(listOf("Class 2", "Class 5"), built.gradeGroups.map { it.gradeLabel })

        val class5 = built.gradeGroups.first { it.gradeKey == "5" }
        assertEquals(listOf("Section A", "Section B"), class5.sections.map { it.sectionLabel })
        val sec5A = class5.sections.first { it.sectionKey == "5A" }
        assertEquals(setOf("COMPUTER", "LIBRARY"), sec5A.entries.map { it.subject }.toSet())

        // 3. Hide entire Class 5 -> only Class 2 visible
        val hideGrade = NotesHierarchyBuilder.build(withNotes.copy(hiddenNoteGrades = listOf("5")), monday)
        assertEquals(listOf("Class 2"), hideGrade.gradeGroups.map { it.gradeLabel })
        assertEquals(3, hideGrade.hiddenSavedEntriesCount)

        // 4. Hide Section 5A -> Class 5 shows only Section B
        val hideSection = NotesHierarchyBuilder.build(withNotes.copy(hiddenNoteSections = listOf("5A")), monday)
        val class5AfterSecHide = hideSection.gradeGroups.first { it.gradeKey == "5" }
        assertEquals(listOf("Section B"), class5AfterSecHide.sections.map { it.sectionLabel })
        assertEquals(2, hideSection.hiddenSavedEntriesCount)

        // 5. Hide subject COMPUTER across all classes -> only LIBRARY 5A and ART 2B remain
        val hideSubject = NotesHierarchyBuilder.build(withNotes.copy(hiddenNoteSubjects = listOf("COMPUTER")), monday)
        assertEquals(setOf("LIBRARY 5A", "ART 2B"), hideSubject.flattenedVisibleEntries.map { it.classKey }.toSet())
        assertEquals(2, hideSubject.hiddenSavedEntriesCount)

        // 6. Hide specific key COMPUTER 5A -> LIBRARY 5A and COMPUTER 5B stay visible
        val hideKey = NotesHierarchyBuilder.build(withNotes.copy(hiddenNoteKeys = listOf("COMPUTER 5A")), monday)
        assertEquals(setOf("LIBRARY 5A", "COMPUTER 5B", "ART 2B"), hideKey.flattenedVisibleEntries.map { it.classKey }.toSet())

        // 7. Search by "Class 5 Section A" narrows cleanly to Section A
        val search5A = NotesHierarchyBuilder.build(withNotes, monday, SavedNotesFilter.ALL, "Class 5 Section A")
        assertEquals(1, search5A.gradeGroups.size)
        assertEquals(listOf("Section A"), search5A.gradeGroups.first().sections.map { it.sectionLabel })
    }

    @Test
    fun check15_ongoingNotification_deduplicatesCurrentClassAndKeepsTimeNoteTopicUpNext() {
        // Monday 2026-11-30 at 08:40 -> Period II (COMPUTER 5A, 8:30 AM - 9:10 AM), Up Next: Period III (ART 2B at 9:10 AM)
        val monday0840 = LocalDateTime.of(2026, 11, 30, 8, 40, 0)
        val withNoteAndTopic = defaultData.copy(
            pn = mapOf("2026-11-30-1" to "Bring lab keys"),
            tp = mapOf("COMPUTER 5A" to listOf(TopicEntry("29/11", "Scratch loops")))
        )

        val content = NotificationHelper.buildOngoingNotificationContent(withNoteAndTopic, monday0840)

        // Header shows active class ONCE with compact P2 badge (never "Per II" / "Peri")
        assertEquals("NOW:  P2  •  COMPUTER  →  Class 5A", content.title)
        assertTrue(content.subtitle.startsWith("NEXT:  P3"))
        // Expanded lines do NOT repeat the active current class/subject
        assertTrue(content.inboxLines.none { it.contains("COMPUTER") || it.contains("Class 5A") })
        // Expanded lines include Time window, Note, Last topic, and Up Next with P3 badge
        assertEquals("Time:  8:30 AM – 9:10 AM", content.inboxLines[0])
        assertTrue(content.inboxLines.contains("Note:  Bring lab keys"))
        assertTrue(content.inboxLines.contains("Last topic:  Scratch loops (29/11)"))
        assertTrue(content.inboxLines.any { it.startsWith("Up Next:  P3") && it.contains("ART") && it.contains("Class 2B") })
    }

    @Test
    fun check16_bulkTopicDeletionAndNotesZipBundler() {
        val existingTp = mapOf(
            "COMPUTER 5A" to listOf(
                TopicEntry("04/12", "Topic A"),
                TopicEntry("02/12", "Topic B"),
                TopicEntry("30/11", "Topic C")
            ),
            "ART 2B" to listOf(TopicEntry("03/12", "Color wheel")),
            "LIBRARY 5A" to listOf(TopicEntry("01/12", "Reading log"))
        )

        // Delete index 0 and 2 from COMPUTER 5A, and the only note from ART 2B
        val (afterDelete, removedCount) = TimetableRepository.applyBulkTopicDeletion(
            existingTp = existingTp,
            selections = mapOf(
                "COMPUTER 5A" to setOf(0, 2),
                "ART 2B" to setOf(0)
            )
        )
        assertEquals(3, removedCount)
        assertFalse(afterDelete.containsKey("ART 2B"))
        assertEquals(listOf(TopicEntry("02/12", "Topic B")), afterDelete["COMPUTER 5A"])
        assertEquals(1, afterDelete["LIBRARY 5A"]?.size)

        // Notes ZIP export must contain per-class .txt files AND one combined .pdf
        val selectedGroups = listOf(
            ExportableClassNotes(
                classKey = "COMPUTER 5A",
                subject = "COMPUTER",
                className = "5A",
                weekdayLabels = listOf("Mon", "Wed"),
                topics = listOf(TopicEntry("02/12", "Topic B"))
            ),
            ExportableClassNotes(
                classKey = "LIBRARY 5A",
                subject = "LIBRARY",
                className = "5A",
                weekdayLabels = listOf("Mon"),
                topics = listOf(TopicEntry("01/12", "Reading log"))
            )
        )
        val zipBytes = NotesPdfAndZipExporter.buildNotesZipBytes(
            teacherName = "Badrinath",
            exportDate = LocalDate.of(2026, 12, 4),
            scopeLabel = "Selected Notes",
            groups = selectedGroups,
            pdfBytesProvider = { "%PDF-1.4\nFAKE_PDF_CONTENT".toByteArray(Charsets.UTF_8) }
        )

        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = zis.readBytes()
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        assertTrue(entries.containsKey("classes/COMPUTER_5A.txt"))
        assertTrue(entries.containsKey("classes/LIBRARY_5A.txt"))
        assertTrue(entries.containsKey("Combined_Teaching_Notes.pdf"))
        assertTrue(entries["classes/COMPUTER_5A.txt"]!!.toString(Charsets.UTF_8).contains("Topic B"))
        assertTrue(entries["Combined_Teaching_Notes.pdf"]!!.toString(Charsets.UTF_8).startsWith("%PDF-1.4"))
    }

    @Test
    fun check17_modularBackupZip_selectiveExportInspectAndMergeVsReplaceImport() {
        val exportDate = LocalDate.of(2026, 12, 4)
        val sourceData = defaultData.copy(
            teacher = "Badrinath",
            activeProfile = DefaultSeedData.WINTER_PRESET_NAME,
            tp = mapOf(
                "COMPUTER 5A" to listOf(
                    TopicEntry("04/12", "Scratch variables"),
                    TopicEntry("01/12", "Scratch loops")
                ),
                "LIBRARY 5A" to listOf(TopicEntry("02/12", "Story summary"))
            ),
            hr = listOf(HolidayRange("2026-12-25", "2026-12-31", "Winter Break"))
        )

        // 1. Export partial ZIP containing ONLY Bell Timings + Teaching Notes
        val partialZip = ModularBackupArchiver.createBackupZipBytes(
            data = sourceData,
            selectedModules = setOf(BackupModule.BELL_TIMINGS, BackupModule.NOTES),
            exportDate = exportDate
        )

        val zipFileNames = mutableSetOf<String>()
        var readableTxt = ""
        ZipInputStream(ByteArrayInputStream(partialZip)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                zipFileNames.add(e.name)
                if (e.name == ModularBackupArchiver.FILE_NOTES_READABLE) {
                    readableTxt = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                e = zis.nextEntry
            }
        }
        assertTrue(zipFileNames.contains(ModularBackupArchiver.FILE_MANIFEST))
        assertTrue(zipFileNames.contains(ModularBackupArchiver.FILE_BELLS))
        assertTrue(zipFileNames.contains(ModularBackupArchiver.FILE_NOTES))
        assertTrue(zipFileNames.contains(ModularBackupArchiver.FILE_NOTES_READABLE))
        assertFalse(zipFileNames.contains(ModularBackupArchiver.FILE_TIMETABLE))
        assertFalse(zipFileNames.contains(ModularBackupArchiver.FILE_HOLIDAYS_SETTINGS))
        assertTrue(readableTxt.contains("Scratch variables"))

        // 2. Inspect ZIP -> detects only BELL_TIMINGS and NOTES
        val inspected = ModularBackupArchiver.inspectBackupBytes(partialZip).getOrThrow()
        assertEquals(setOf(BackupModule.BELL_TIMINGS, BackupModule.NOTES), inspected.availableModules)
        assertEquals("2026-12-04", inspected.exportedDate)
        assertEquals("Badrinath", inspected.teacherName)

        // 3. Selective import of NOTES ONLY in MERGE mode onto existing device data
        val existingDevice = defaultData.copy(
            teacher = "Existing Teacher",
            activeProfile = null,
            tp = mapOf(
                "COMPUTER 5A" to listOf(
                    TopicEntry("04/12", "Scratch variables"), // duplicate of backup -> should NOT duplicate
                    TopicEntry("03/12", "Local note to keep")
                )
            )
        )
        val mergedResult = ModularBackupArchiver.applySelectiveImport(
            current = existingDevice,
            archive = inspected,
            selectedModules = setOf(BackupModule.NOTES),
            notesImportMode = NotesImportMode.MERGE
        )
        // Unchecked modules (Bell timings & Teacher name) must stay completely untouched!
        assertEquals("Existing Teacher", mergedResult.teacher)
        assertEquals(null, mergedResult.activeProfile)
        // Notes merged cleanly with deduplication
        val comp5ANotes = mergedResult.tp["COMPUTER 5A"].orEmpty()
        assertEquals(3, comp5ANotes.size)
        assertTrue(comp5ANotes.any { it.t == "Local note to keep" })
        assertTrue(comp5ANotes.any { it.t == "Scratch loops" })
        assertEquals(1, mergedResult.tp["LIBRARY 5A"]?.size)

        // 4. Selective import of NOTES + BELL_TIMINGS in REPLACE mode
        val replacedResult = ModularBackupArchiver.applySelectiveImport(
            current = existingDevice,
            archive = inspected,
            selectedModules = setOf(BackupModule.BELL_TIMINGS, BackupModule.NOTES),
            notesImportMode = NotesImportMode.REPLACE
        )
        assertEquals(DefaultSeedData.WINTER_PRESET_NAME, replacedResult.activeProfile)
        assertEquals(2, replacedResult.tp["COMPUTER 5A"]?.size)
        assertFalse(replacedResult.tp["COMPUTER 5A"]!!.any { it.t == "Local note to keep" })
        // Teacher name still untouched because TIMETABLE was not selected
        assertEquals("Existing Teacher", replacedResult.teacher)

        // 5. Full 4-module ZIP backup includes all 4 modules
        val fullZip = ModularBackupArchiver.createBackupZipBytes(
            data = sourceData,
            selectedModules = BackupModule.entries.toSet(),
            exportDate = exportDate
        )
        val fullInspected = ModularBackupArchiver.inspectBackupBytes(fullZip).getOrThrow()
        assertEquals(BackupModule.entries.toSet(), fullInspected.availableModules)
    }

    @Test
    fun check18_notesDraftStore_autoSaveRecoveryAndClearing() {
        var state = NotesDraftStoreState()
        assertNull(state.mostRecentNotesTabDraft())

        // 1. Auto-save a general "+ Add note" draft and a class-scoped "+ Log" draft
        state = NotesDraftStore.applySaveAddDraft(
            current = state,
            preselectedClassKey = null,
            classKey = "COMPUTER 5A",
            topicText = "Started Scratch broadcast events",
            savedAtMillis = 1_700_000_001_000L
        )
        state = NotesDraftStore.applySaveAddDraft(
            current = state,
            preselectedClassKey = "ART 2B",
            classKey = "ART 2B",
            topicText = "Watercolor warm vs cool shades",
            savedAtMillis = 1_700_000_002_000L
        )
        assertEquals("Started Scratch broadcast events", state.getAddDraft(null)?.topicText)
        assertEquals("Watercolor warm vs cool shades", state.getAddDraft("ART 2B")?.topicText)

        // Most recent draft should be the ART 2B scoped draft
        val recentAdd = state.mostRecentNotesTabDraft()
        assertTrue(recentAdd is RecoverableNotesDraft.Add)
        assertEquals("ART 2B", recentAdd?.classLabel)

        // 2. Auto-save an edit draft with a newer timestamp -> becomes most recent recoverable draft
        state = NotesDraftStore.applySaveEditDraft(
            current = state,
            classKey = "COMPUTER 5A",
            topicIndex = 0,
            dateLabel = "04/12",
            topicText = "Scratch broadcast events & homework sheet",
            savedAtMillis = 1_700_000_005_000L
        )
        val recentEdit = state.mostRecentNotesTabDraft()
        assertTrue(recentEdit is RecoverableNotesDraft.Edit)
        assertEquals("Scratch broadcast events & homework sheet", recentEdit?.previewText)
        assertEquals("Scratch broadcast events & homework sheet", state.getEditDraft("COMPUTER 5A", 0)?.topicText)
        assertNull(state.getEditDraft("COMPUTER 5A", 1))

        // 3. Auto-save period-sheet drafts and verify cap of latest 15 drafts
        for (i in 1..18) {
            state = NotesDraftStore.applySavePeriodDraft(
                current = state,
                dateIso = "2026-12-%02d".format(i),
                periodIndex = 1,
                noteText = "Lab note $i",
                topicText = "Topic $i",
                savedAtMillis = 1_700_000_010_000L + (i * 1_000L)
            )
        }
        assertEquals(15, state.periodDrafts.size)
        assertNull(state.getPeriodDraft("2026-12-01", 1))
        assertEquals("Topic 18", state.getPeriodDraft("2026-12-18", 1)?.topicText)

        // 4. Moshi JSON serialization round-trip preserves all draft types faithfully
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(NotesDraftStoreState::class.java)
        val restored = adapter.fromJson(adapter.toJson(state))
        assertNotNull(restored)
        assertEquals(state, restored)

        // 5. Clearing drafts & blanking text removes entries cleanly
        state = NotesDraftStore.applyClearAddDraft(state, "ART 2B")
        assertNull(state.getAddDraft("ART 2B"))
        state = NotesDraftStore.applySaveAddDraft(state, null, "COMPUTER 5A", "   ", 1_700_000_050_000L)
        assertNull(state.getAddDraft(null))
        state = NotesDraftStore.applyClearPeriodDraft(state, "2026-12-18", 1)
        assertNull(state.getPeriodDraft("2026-12-18", 1))

        // 6. Timestamp formatter outputs non-empty strings for 12h and 24h modes
        assertTrue(NotesDraftStore.formatDraftTimestamp(1_700_000_005_000L, use24h = true).isNotEmpty())
        assertTrue(NotesDraftStore.formatDraftTimestamp(1_700_000_005_000L, use24h = false).isNotEmpty())
        assertEquals("", NotesDraftStore.formatDraftTimestamp(0L, use24h = true))
    }

    @Test
    fun check19_autoBackupConfig_durationIntervalsDueCheckAndPruning() {
        val oneDayMs = 24L * 60L * 60L * 1000L
        val baseTime = 1_700_000_000_000L

        // 1. Duration intervals match Daily (1d), Weekly (7d), Monthly (30d)
        assertEquals(1L, AutoBackupFrequency.DAILY.intervalDays)
        assertEquals(7L, AutoBackupFrequency.WEEKLY.intervalDays)
        assertEquals(30L, AutoBackupFrequency.MONTHLY.intervalDays)
        assertEquals(AutoBackupFrequency.DAILY, AutoBackupFrequency.fromId("daily"))
        assertEquals(AutoBackupFrequency.WEEKLY, AutoBackupFrequency.fromId("weekly"))
        assertEquals(AutoBackupFrequency.MONTHLY, AutoBackupFrequency.fromId("monthly"))
        assertEquals(AutoBackupFrequency.WEEKLY, AutoBackupFrequency.fromId("unknown"))

        // 2. Disabled config is never due
        val disabled = AutoBackupConfig(enabled = false, frequencyId = AutoBackupFrequency.DAILY.id)
        assertFalse(AutoBackupStore.isBackupDue(disabled, baseTime))
        assertEquals(0L, AutoBackupStore.nextBackupEpochMillis(disabled, baseTime))

        // 3. Enabled config with no previous backup is immediately due
        val freshDaily = AutoBackupConfig(enabled = true, frequencyId = AutoBackupFrequency.DAILY.id)
        assertTrue(AutoBackupStore.isBackupDue(freshDaily, baseTime))
        assertEquals(0L, AutoBackupStore.initialDelayMillis(freshDaily, baseTime))

        // 4. Daily / Weekly / Monthly due boundary checks
        val afterDaily = freshDaily.copy(lastBackupEpochMillis = baseTime)
        assertFalse(AutoBackupStore.isBackupDue(afterDaily, baseTime + oneDayMs - 1_000L))
        assertTrue(AutoBackupStore.isBackupDue(afterDaily, baseTime + oneDayMs))
        assertEquals(baseTime + oneDayMs, AutoBackupStore.nextBackupEpochMillis(afterDaily, baseTime + 1_000L))

        val afterWeekly = AutoBackupConfig(
            enabled = true,
            frequencyId = AutoBackupFrequency.WEEKLY.id,
            lastBackupEpochMillis = baseTime
        )
        assertFalse(AutoBackupStore.isBackupDue(afterWeekly, baseTime + 6L * oneDayMs))
        assertTrue(AutoBackupStore.isBackupDue(afterWeekly, baseTime + 7L * oneDayMs))

        val afterMonthly = AutoBackupConfig(
            enabled = true,
            frequencyId = AutoBackupFrequency.MONTHLY.id,
            lastBackupEpochMillis = baseTime
        )
        assertFalse(AutoBackupStore.isBackupDue(afterMonthly, baseTime + 29L * oneDayMs))
        assertTrue(AutoBackupStore.isBackupDue(afterMonthly, baseTime + 30L * oneDayMs))

        // 5. Retention pruning keeps newest 5 snapshots and prunes oldest extras
        val records = (1..8).map { idx ->
            AutoBackupRecord(
                fileName = "backup_$idx.zip",
                filePath = "/tmp/backup_$idx.zip",
                createdAtMillis = baseTime - idx * oneDayMs,
                sizeBytes = 2048L * idx
            )
        }
        val toPrune = AutoBackupStore.selectFilesToPrune(records, keepCount = 5)
        assertEquals(listOf("backup_6.zip", "backup_7.zip", "backup_8.zip"), toPrune.map { it.fileName })

        // 6. Auto-backup filename, formatting, and Moshi JSON round-trip
        val fname = AutoBackupStore.autoBackupFileName(baseTime, AutoBackupFrequency.MONTHLY)
        assertTrue(fname.startsWith("PeriodTimer_AutoBackup_monthly_"))
        assertTrue(fname.endsWith(".zip"))
        assertEquals("Never", AutoBackupStore.formatDateTime(0L, use24h = false))
        assertTrue(AutoBackupStore.formatDateTime(baseTime, use24h = true).isNotEmpty())
        assertEquals("512 B", AutoBackupStore.formatFileSize(512L))

        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(AutoBackupConfig::class.java)
        val roundTripped = adapter.fromJson(adapter.toJson(afterMonthly))
        assertEquals(afterMonthly, roundTripped)
    }

    @Test
    fun check20_computerLabComparator_rulesOverridesLiveAndWeeklySummary() {
        // 1. Target Class 3-5 matching works for ANY subject in grades 3, 4, 5 and excludes 1-2, 6+, and free
        assertTrue(ComputerLabComparator.isTargetGradeClass3To5("COMPUTER 5A"))
        assertTrue(ComputerLabComparator.isTargetGradeClass3To5("ART 3A"))
        assertTrue(ComputerLabComparator.isTargetGradeClass3To5("LIBRARY 4B"))
        assertTrue(ComputerLabComparator.isTargetGradeClass3To5("GAMES 3B"))
        assertTrue(ComputerLabComparator.isTargetGradeClass3To5("CLA 3A"))
        assertFalse(ComputerLabComparator.isTargetGradeClass3To5("ART 2B"))
        assertFalse(ComputerLabComparator.isTargetGradeClass3To5("LIBRARY 1A"))
        assertFalse(ComputerLabComparator.isTargetGradeClass3To5("VE 6A"))
        assertFalse(ComputerLabComparator.isTargetGradeClass3To5("COMPUTER 8A"))
        assertFalse(ComputerLabComparator.isTargetGradeClass3To5(""))

        // 2. Both comparison rules behave accurately
        assertTrue(ComputerLabComparator.isOtherSlotLabFree("", LabFreeRule.FREE_ONLY))
        assertFalse(ComputerLabComparator.isOtherSlotLabFree("LIBRARY 7B", LabFreeRule.FREE_ONLY))
        assertFalse(ComputerLabComparator.isOtherSlotLabFree("COMPUTER 8A", LabFreeRule.FREE_ONLY))

        assertTrue(ComputerLabComparator.isOtherSlotLabFree("", LabFreeRule.FREE_OR_NON_COMPUTER))
        assertTrue(ComputerLabComparator.isOtherSlotLabFree("LIBRARY 7B", LabFreeRule.FREE_OR_NON_COMPUTER))
        assertTrue(ComputerLabComparator.isOtherSlotLabFree("MATHS 9A", LabFreeRule.FREE_OR_NON_COMPUTER))
        assertFalse(ComputerLabComparator.isOtherSlotLabFree("COMPUTER 8A", LabFreeRule.FREE_OR_NON_COMPUTER))
        assertFalse(ComputerLabComparator.isOtherSlotLabFree("CS 10B", LabFreeRule.FREE_OR_NON_COMPUTER))
        assertFalse(ComputerLabComparator.isOtherSlotLabFree("ICT LAB 7A", LabFreeRule.FREE_OR_NON_COMPUTER))

        // Monday 2026-11-30 default timetable:
        // Per I (0): "", Per II (1): COMPUTER 5A, Per III (2): ART 2B, Per IV (3): COMPUTER 3A,
        // Per V (4): "", Per VI (5): COMPUTER 4A, Per VII (6): ART 1B, Per VIII (7): LIBRARY 5A
        val otherTeacherMonday = listOf(
            "",            // Per I: free
            "COMPUTER 8A", // Per II: busy (Computer)
            "",            // Per III: free (user has ART 2B -> not Class 3-5)
            "LIBRARY 7B",  // Per IV: non-Computer (free under FREE_OR_NON_COMPUTER, busy under FREE_ONLY)
            "COMPUTER 9A", // Per V: busy
            "",            // Per VI: free (user has COMPUTER 4A -> free under both rules)
            "COMPUTER 10A",// Per VII
            ""             // Per VIII: free (user has LIBRARY 5A -> free under both rules)
        )
        val otherGrid = mapOf("1" to otherTeacherMonday)

        // 3. Disabled returns null
        val disabledData = defaultData.copy(labFreeEnabled = false, labTeacherTt = otherGrid)
        val mondayPer2 = LocalDateTime.of(2026, 11, 30, 8, 40, 0) // Per II: COMPUTER 5A
        assertNull(
            ComputerLabComparator.evaluateLiveStatus(
                disabledData,
                ScheduleEngine.evaluateLiveState(disabledData, mondayPer2)
            )
        )

        // 4. Enabled during Class 2B (Per III at 09:20) returns null (outside Class 3-5)
        val enabledNonComp = defaultData.copy(
            labFreeEnabled = true,
            labFreeRule = LabFreeRule.FREE_OR_NON_COMPUTER.id,
            labTeacherName = "Mr. Sharma",
            labTeacherTt = otherGrid
        )
        val mondayPer3 = LocalDateTime.of(2026, 11, 30, 9, 20, 0) // Per III: ART 2B
        assertNull(
            ComputerLabComparator.evaluateLiveStatus(
                enabledNonComp,
                ScheduleEngine.evaluateLiveState(enabledNonComp, mondayPer3)
            )
        )

        // 5. Enabled during Per II (COMPUTER 5A) -> BusyNow with nextFreeToday = Period IV (COMPUTER 3A) under FREE_OR_NON_COMPUTER
        val per2Status = ComputerLabComparator.evaluateLiveStatus(
            enabledNonComp,
            ScheduleEngine.evaluateLiveState(enabledNonComp, mondayPer2)
        )
        assertTrue(per2Status is ComputerLabLiveStatus.BusyNow)
        val busy2 = per2Status as ComputerLabLiveStatus.BusyNow
        assertEquals("COMPUTER 8A", busy2.otherSlotText)
        assertEquals("IV", busy2.nextFreeToday?.periodRoman)
        assertEquals("COMPUTER 3A", busy2.nextFreeToday?.myClassText)

        // 6. During Per IV (COMPUTER 3A at 10:00) where other teacher has LIBRARY 7B:
        //    FreeNow under FREE_OR_NON_COMPUTER, BusyNow under FREE_ONLY (with nextFreeToday = Per VI)
        val mondayPer4 = LocalDateTime.of(2026, 11, 30, 10, 0, 0)
        val per4FreeNonComp = ComputerLabComparator.evaluateLiveStatus(
            enabledNonComp,
            ScheduleEngine.evaluateLiveState(enabledNonComp, mondayPer4)
        )
        assertTrue(per4FreeNonComp is ComputerLabLiveStatus.FreeNow)
        assertTrue((per4FreeNonComp as ComputerLabLiveStatus.FreeNow).reason.contains("LIBRARY 7B"))

        val enabledFreeOnly = enabledNonComp.copy(labFreeRule = LabFreeRule.FREE_ONLY.id)
        val per4BusyFreeOnly = ComputerLabComparator.evaluateLiveStatus(
            enabledFreeOnly,
            ScheduleEngine.evaluateLiveState(enabledFreeOnly, mondayPer4)
        )
        assertTrue(per4BusyFreeOnly is ComputerLabLiveStatus.BusyNow)
        assertEquals("VI", (per4BusyFreeOnly as ComputerLabLiveStatus.BusyNow).nextFreeToday?.periodRoman)

        // 7. Respects one-day period override: overriding Per I to ART 4A triggers FreeNow since other teacher is free in Per I
        val overriddenData = enabledFreeOnly.copy(
            ov = mapOf("2026-11-30" to mapOf("0" to "ART 4A"))
        )
        val mondayPer1 = LocalDateTime.of(2026, 11, 30, 8, 0, 0)
        val per1Status = ComputerLabComparator.evaluateLiveStatus(
            overriddenData,
            ScheduleEngine.evaluateLiveState(overriddenData, mondayPer1)
        )
        assertTrue(per1Status is ComputerLabLiveStatus.FreeNow)
        assertEquals("ART 4A", (per1Status as ComputerLabLiveStatus.FreeNow).myClassText)

        // 8. Weekly comparison summary for Monday-only grid
        val mondayOnlyMine = mapOf("1" to defaultData.tt["1"]!!)
        val summaryNonComp = ComputerLabComparator.computeWeeklyComparison(
            mondayOnlyMine,
            otherGrid,
            LabFreeRule.FREE_OR_NON_COMPUTER
        )
        // Monday has 4 Class 3-5 periods: COMPUTER 5A (busy), COMPUTER 3A (free), COMPUTER 4A (free), LIBRARY 5A (free)
        assertEquals(4, summaryNonComp.totalClass3To5Periods)
        assertEquals(3, summaryNonComp.freeLabPeriods)
        assertEquals(1, summaryNonComp.busyLabPeriods)

        val summaryFreeOnly = ComputerLabComparator.computeWeeklyComparison(
            mondayOnlyMine,
            otherGrid,
            LabFreeRule.FREE_ONLY
        )
        assertEquals(4, summaryFreeOnly.totalClass3To5Periods)
        assertEquals(2, summaryFreeOnly.freeLabPeriods)
        assertEquals(2, summaryFreeOnly.busyLabPeriods)
    }

    @Test
    fun check21_bellScheduleActivation_immediateApplyClearsTodayOverrideAndUpdatesNextClass() {
        val today = LocalDate.of(2026, 11, 30) // Monday
        val futureExamDate = LocalDate.of(2026, 12, 4) // Friday
        val twoPm = LocalDateTime.of(2026, 11, 30, 14, 0, 0) // 2:00 PM

        // Under Default bells (7:30 AM – 1:40 PM), 2:00 PM is SchoolOver and next class uses Default (7:50 AM)
        val initialLive = ScheduleEngine.evaluateLiveState(defaultData, twoPm)
        assertTrue(initialLive.phase is LiveSchedulePhase.SchoolOver)
        val initialNext = (initialLive.phase as LiveSchedulePhase.SchoolOver).nextSchoolDay
        assertEquals(7 * 60 + 50, initialNext?.startMinutes)

        // 1. Editing Winter preset immediately activates it AND clears stale today override while preserving future overrides
        val customWinter = DefaultSeedData.winterBells().map { slot ->
            if (slot.k == 0) slot.copy(s = 10 * 60 + 5, e = 10 * 60 + 45) else slot
        }
        val withStaleTodayAndFuture = defaultData.copy(
            sched = mapOf(
                ScheduleEngine.isoDate(today) to "NonExistentOld",
                ScheduleEngine.isoDate(futureExamDate) to DefaultSeedData.WINTER_PRESET_NAME
            )
        )
        val afterEditWinter = TimetableRepository.applySaveBellSchedule(
            current = withStaleTodayAndFuture,
            scheduleName = DefaultSeedData.WINTER_PRESET_NAME,
            slots = customWinter,
            activateForAllDays = true,
            today = today
        )
        assertEquals(DefaultSeedData.WINTER_PRESET_NAME, afterEditWinter.activeProfile)
        assertFalse(afterEditWinter.sched.containsKey(ScheduleEngine.isoDate(today)))
        assertEquals(DefaultSeedData.WINTER_PRESET_NAME, afterEditWinter.sched[ScheduleEngine.isoDate(futureExamDate)])

        // At 2:00 PM under Winter bells, we are now inside Period VI (13:35–14:10), NOT SchoolOver!
        val liveWinter2pm = ScheduleEngine.evaluateLiveState(afterEditWinter, twoPm)
        assertTrue(liveWinter2pm.phase is LiveSchedulePhase.InSlot)
        assertEquals(5, (liveWinter2pm.phase as LiveSchedulePhase.InSlot).slot.k)

        // After Winter school ends (4:00 PM), next school day first class uses edited Winter Period I (10:05 AM)
        val fourPm = LocalDateTime.of(2026, 11, 30, 16, 0, 0)
        val liveWinter4pm = ScheduleEngine.evaluateLiveState(afterEditWinter, fourPm)
        assertTrue(liveWinter4pm.phase is LiveSchedulePhase.SchoolOver)
        val nextWinterClass = (liveWinter4pm.phase as LiveSchedulePhase.SchoolOver).nextSchoolDay
        assertEquals(10 * 60 + 5, nextWinterClass?.startMinutes)
        assertTrue(nextWinterClass?.formattedSummary?.contains("10:05 AM") == true)

        // 2. Editing Default bells (shifted +60 min -> starts 8:30 AM, Period I 8:50 AM) immediately activates Default
        val shiftedDefault = BellNoticeParser.shiftAllSlots(defaultData.bells, 60).getOrThrow()
        val afterEditDefault = TimetableRepository.applySaveBellSchedule(
            current = afterEditWinter,
            scheduleName = null,
            slots = shiftedDefault,
            activateForAllDays = true,
            today = today
        )
        assertNull(afterEditDefault.activeProfile)
        assertEquals("Default (8:30 AM)", ScheduleEngine.defaultScheduleDisplayName(afterEditDefault))
        assertEquals("8:30 AM – 2:40 PM", ScheduleEngine.scheduleTimeSpanLabel(afterEditDefault.bells, use24h = false))
        val liveDefault4pm = ScheduleEngine.evaluateLiveState(afterEditDefault, fourPm)
        assertTrue(liveDefault4pm.phase is LiveSchedulePhase.SchoolOver)
        assertEquals(8 * 60 + 50, (liveDefault4pm.phase as LiveSchedulePhase.SchoolOver).nextSchoolDay?.startMinutes)

        // 3. Creating a schedule copy activates it immediately; switching back via applySetActiveBellSchedule clears today override
        val afterCopy = TimetableRepository.applyCreateBellScheduleCopy(
            current = afterEditDefault,
            newName = "Half Day",
            sourceSlots = DefaultSeedData.winterBells(),
            activateForAllDays = true,
            today = today
        )
        assertEquals("Half Day", afterCopy.activeProfile)
        assertTrue(afterCopy.prof.containsKey("Half Day"))

        val withTodayOverride = afterCopy.copy(
            sched = afterCopy.sched + (ScheduleEngine.isoDate(today) to DefaultSeedData.WINTER_PRESET_NAME)
        )
        val switchedToDefault = TimetableRepository.applySetActiveBellSchedule(
            current = withTodayOverride,
            scheduleName = null,
            today = today
        )
        assertNull(switchedToDefault.activeProfile)
        assertFalse(switchedToDefault.sched.containsKey(ScheduleEngine.isoDate(today)))
        assertEquals(DefaultSeedData.WINTER_PRESET_NAME, switchedToDefault.sched[ScheduleEngine.isoDate(futureExamDate)])
    }

    @Test
    fun check22_newFeatures_updateCheckerVoiceCalendarAndSyllabusSync() {
        // 1. GitHub Releases Update Checker: slug normalization, semantic version compare, and release JSON parsing
        assertEquals("teacher/period-timer", GitHubUpdateChecker.normalizeRepoSlug("https://github.com/teacher/period-timer"))
        assertEquals("teacher/period-timer", GitHubUpdateChecker.normalizeRepoSlug("github.com/teacher/period-timer/releases"))
        assertEquals("teacher/period-timer", GitHubUpdateChecker.normalizeRepoSlug("teacher/period-timer.git"))
        assertNull(GitHubUpdateChecker.normalizeRepoSlug("invalid-slug-only"))

        assertTrue(GitHubUpdateChecker.isRemoteNewer("1.0.5", 5, "v1.0.6"))
        assertTrue(GitHubUpdateChecker.isRemoteNewer("1.0.9", 9, "v1.1.0"))
        assertFalse(GitHubUpdateChecker.isRemoteNewer("1.0.5", 5, "v1.0.5"))
        assertFalse(GitHubUpdateChecker.isRemoteNewer("1.0.5", 5, "v1.0.4"))

        val sampleReleaseJson = """
            {
              "tag_name": "v1.0.12",
              "name": "Period Timer v1.0.12",
              "body": "Added Monthly Calendar and Syllabus Sync",
              "published_at": "2026-12-05T10:00:00Z",
              "html_url": "https://github.com/teacher/period-timer/releases/tag/v1.0.12",
              "assets": [
                {
                  "name": "PeriodTimer-v1.0.12.apk",
                  "browser_download_url": "https://github.com/teacher/period-timer/releases/download/v1.0.12/PeriodTimer-v1.0.12.apk"
                }
              ]
            }
        """.trimIndent()
        val parsedRelease = GitHubUpdateChecker.parseLatestReleaseJson(sampleReleaseJson).getOrThrow()
        assertEquals("v1.0.12", parsedRelease.tagName)
        assertEquals("2026-12-05", parsedRelease.publishedAt)
        assertEquals(
            "https://github.com/teacher/period-timer/releases/download/v1.0.12/PeriodTimer-v1.0.12.apk",
            parsedRelease.apkDownloadUrl
        )

        // Automatic startup popup gating (Download / Ignore / newer version re-triggers)
        val avail12 = UpdateCheckResult.UpdateAvailable(currentVersion = "v1.0.11", release = parsedRelease)
        val avail13 = UpdateCheckResult.UpdateAvailable(
            currentVersion = "v1.0.11",
            release = parsedRelease.copy(tagName = "v1.0.13")
        )
        assertTrue(GitHubUpdateChecker.shouldShowAutomaticPopup(true, "", avail12))
        assertFalse(GitHubUpdateChecker.shouldShowAutomaticPopup(true, "v1.0.12", avail12))
        assertFalse(GitHubUpdateChecker.shouldShowAutomaticPopup(true, "V1.0.12", avail12))
        assertTrue(GitHubUpdateChecker.shouldShowAutomaticPopup(true, "v1.0.12", avail13))
        assertFalse(GitHubUpdateChecker.shouldShowAutomaticPopup(false, "", avail12))
        assertFalse(
            GitHubUpdateChecker.shouldShowAutomaticPopup(
                true,
                "",
                UpdateCheckResult.UpToDate("v1.0.12", "v1.0.12", parsedRelease.htmlUrl)
            )
        )
        assertFalse(GitHubUpdateChecker.shouldShowAutomaticPopup(true, "", UpdateCheckResult.Error("Offline")))

        // version.json manifest parsing (raw.githubusercontent.com primary source) & exact versionCode check
        assertEquals(
            "https://raw.githubusercontent.com/andysavegames/Periods-Tracker/main/version.json",
            GitHubUpdateChecker.buildRawVersionJsonUrl("andysavegames/Periods-Tracker")
        )
        assertEquals(
            "andysavegames/Periods-Tracker",
            GitHubUpdateChecker.normalizeRepoSlug("https://raw.githubusercontent.com/andysavegames/Periods-Tracker/main/version.json")
        )
        val manifestJson = """
            {
              "versionCode": 15,
              "versionName": "1.0.15",
              "tagName": "v1.0.15",
              "apkFileName": "PeriodTimer-v1.0.15.apk",
              "apkUrl": "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.15/PeriodTimer-v1.0.15.apk",
              "releaseUrl": "https://github.com/andysavegames/Periods-Tracker/releases/tag/v1.0.15",
              "releaseNotes": "In-app downloader with progress bar",
              "publishedAt": "2026-12-05"
            }
        """.trimIndent()
        val parsedManifest = GitHubUpdateChecker.parseVersionManifestJson(
            manifestJson,
            "andysavegames/Periods-Tracker"
        ).getOrThrow()
        assertEquals(15, parsedManifest.remoteVersionCode)
        assertEquals("v1.0.15", parsedManifest.tagName)
        assertEquals("PeriodTimer-v1.0.15.apk", parsedManifest.apkFileName)
        assertEquals("version.json", parsedManifest.sourceLabel)
        assertTrue(GitHubUpdateChecker.isRemoteNewer("1.0.12", 12, parsedManifest.tagName, parsedManifest.remoteVersionCode))
        assertFalse(GitHubUpdateChecker.isRemoteNewer("1.0.15", 15, parsedManifest.tagName, parsedManifest.remoteVersionCode))
        assertFalse(GitHubUpdateChecker.isRemoteNewer("1.0.20", 20, parsedManifest.tagName, parsedManifest.remoteVersionCode))

        // In-app APK downloader helpers (HTTPS validation, filename sanitization, byte formatting, progress state)
        assertTrue(ApkUpdateDownloader.isValidDownloadUrl(parsedManifest.apkDownloadUrl!!))
        assertFalse(ApkUpdateDownloader.isValidDownloadUrl("http://insecure.example.com/app.apk"))
        assertFalse(ApkUpdateDownloader.isValidDownloadUrl("javascript:alert(1)"))
        assertEquals("PeriodTimer-v1.0.15.apk", ApkUpdateDownloader.sanitizeApkFileName("PeriodTimer-v1.0.15.apk", "v1.0.15"))
        assertEquals("PeriodTimer-v1.0.15.apk", ApkUpdateDownloader.sanitizeApkFileName(null, "v1.0.15"))
        assertEquals("0 B", ApkUpdateDownloader.formatByteSize(0L))
        assertEquals("512 KB", ApkUpdateDownloader.formatByteSize(512L * 1024L))
        assertEquals("12.5 MB", ApkUpdateDownloader.formatByteSize((12.5 * 1024 * 1024).toLong()))

        val dlProgress = UpdateDownloadState.Downloading(
            tagName = "v1.0.15",
            fileName = "PeriodTimer-v1.0.15.apk",
            downloadedBytes = 5L * 1024 * 1024,
            totalBytes = 20L * 1024 * 1024
        )
        assertEquals(25, dlProgress.percent)
        assertEquals(0.25f, dlProgress.progressFraction!!, 0.001f)

        // Snake_case version.json aliases, master branch normalization & MIME-based release APK matching
        assertEquals(
            "andysavegames/Periods-Tracker",
            GitHubUpdateChecker.normalizeRepoSlug("https://raw.githubusercontent.com/andysavegames/Periods-Tracker/master/version.json")
        )
        val snakeManifestJson = """
            {
              "version_code": 18,
              "version_name": "1.0.18",
              "download_url": "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.18/PeriodTimer-v1.0.18.apk",
              "release_notes": "Snake case manifest support"
            }
        """.trimIndent()
        val parsedSnake = GitHubUpdateChecker.parseVersionManifestJson(
            snakeManifestJson,
            "andysavegames/Periods-Tracker"
        ).getOrThrow()
        assertEquals(18, parsedSnake.remoteVersionCode)
        assertEquals("v1.0.18", parsedSnake.tagName)
        assertEquals(
            "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.18/PeriodTimer-v1.0.18.apk",
            parsedSnake.apkDownloadUrl
        )

        val mimeReleaseJson = """
            {
              "tag_name": "v1.0.19",
              "html_url": "https://github.com/andysavegames/Periods-Tracker/releases/tag/v1.0.19",
              "assets": [
                {
                  "name": "period-timer-build",
                  "content_type": "application/vnd.android.package-archive",
                  "browser_download_url": "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.19/period-timer-build"
                }
              ]
            }
        """.trimIndent()
        val parsedMimeRelease = GitHubUpdateChecker.parseLatestReleaseJson(mimeReleaseJson).getOrThrow()
        assertEquals(
            "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.19/period-timer-build",
            parsedMimeRelease.apkDownloadUrl
        )

        // 2. Spoken Bell Announcements & Chime Styles
        assertEquals(BellChimeStyle.SCHOOL_BELL, BellChimeStyle.fromId("school_bell"))
        assertEquals(BellChimeStyle.DEFAULT, BellChimeStyle.fromId("unknown_style"))
        val startScript = BellAudioAnnouncer.buildSpokenScript(
            title = "Period IV: COMPUTER 5A",
            body = "11:55 AM to 12:30 PM, class 5A"
        )
        assertEquals("Period 4. COMPUTER 5A.", startScript)
        val warnScript = BellAudioAnnouncer.buildSpokenScript(
            title = "5 min left in P3",
            body = "GO TO: P4  •  COMPUTER  →  Class 5A  (11:55 AM)"
        )
        assertTrue(warnScript.contains("5 minutes left in Period 3"))
        assertTrue(warnScript.contains("Next class"))
        assertTrue(warnScript.contains("Period 4"))
        assertEquals(
            "Period 2. COMPUTER 5A.",
            BellAudioAnnouncer.buildSpokenScript(title = "P2: COMPUTER 5A", body = "")
        )

        // 3. Monthly Calendar View builder
        val decMonth = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 5)
        val calendarData = defaultData.copy(
            hr = listOf(HolidayRange(a = "2026-12-25", b = "2026-12-26", n = "Winter Break")),
            hol = mapOf("2026-12-10" to true),
            sched = mapOf("2026-12-15" to DefaultSeedData.WINTER_PRESET_NAME),
            ov = mapOf("2026-12-16" to mapOf("0" to "COMPUTER 5A")),
            pn = mapOf("2026-12-17-1" to "Bring lab worksheets")
        )
        val grid = MonthlyCalendarBuilder.buildMonth(calendarData, decMonth, selectedDate = today, today = today)
        assertTrue(grid.weeks.all { it.size == 7 })
        assertEquals(3, grid.holidayDayCount) // Dec 10, Dec 25, Dec 26
        assertEquals(1, grid.customBellDayCount) // Dec 15
        assertEquals(2, grid.modifiedDayCount) // Dec 16 (ov) + Dec 17 (pn)
        val dec25Cell = grid.weeks.flatten().first { it.date == LocalDate.of(2026, 12, 25) }
        assertTrue(dec25Cell.isHoliday)
        assertEquals("Winter Break", dec25Cell.holidayLabel)
        val dec15Cell = grid.weeks.flatten().first { it.date == LocalDate.of(2026, 12, 15) }
        assertEquals(DefaultSeedData.WINTER_PRESET_NAME, dec15Cell.customBellName)

        // 4. Syllabus / Chapter Sync Tracker (Compare Sections)
        val discovered = SyllabusSyncEngine.discoverTimetableTracks(defaultData)
        val grade5Comp = discovered.firstOrNull { it.grade == "5" && it.subject == "COMPUTER" }
        assertNotNull(grade5Comp)
        assertEquals(listOf("5A", "5B"), grade5Comp!!.sections)

        var tracks = SyllabusSyncEngine.upsertTrack(emptyList(), "5", "COMPUTER", listOf("5A", "5B"))
        val trackKey = tracks.first().trackKey
        tracks = SyllabusSyncEngine.addChaptersBulk(
            tracks,
            trackKey,
            listOf("Ch 1: Basics", "Ch 2: Keyboard", "Ch 3: Paint")
        )
        val ch1Id = tracks.first().chapters[0].id
        val ch2Id = tracks.first().chapters[1].id

        // Mark Ch 1 done for 5A & 5B -> In sync (1/3)
        tracks = SyllabusSyncEngine.toggleChapterSection(tracks, trackKey, ch1Id, "5A")
        tracks = SyllabusSyncEngine.toggleChapterSection(tracks, trackKey, ch1Id, "5B")
        val synced = SyllabusSyncEngine.analyzeTrack(tracks.first())
        assertTrue(synced.isInSync)
        assertEquals(0, synced.gapChapters)
        assertTrue(synced.syncBadgeText.contains("In sync"))

        // Mark Ch 2 done only for 5A -> Out of sync (5B behind by 1 chapter)
        tracks = SyllabusSyncEngine.toggleChapterSection(tracks, trackKey, ch2Id, "5A")
        val lagging = SyllabusSyncEngine.analyzeTrack(tracks.first())
        assertFalse(lagging.isInSync)
        assertEquals("5A", lagging.aheadSection)
        assertEquals("5B", lagging.behindSection)
        assertEquals(1, lagging.gapChapters)
        assertTrue(lagging.syncBadgeText.contains("5B behind by 1"))
        assertTrue(lagging.catchUpSummary?.contains("Ch 2: Keyboard") == true)

        // 5. Modular Backup ZIP round-trips new voice/chime/repo/syllabus fields cleanly
        val richData = calendarData.copy(
            voiceAnnounce = true,
            chimeStyle = BellChimeStyle.SOFT_CHIME.id,
            customChimeUri = "content://media/internal/audio/media/42",
            customChimeTitle = "Argon",
            githubRepo = "teacher/period-timer",
            syllabus = tracks
        )
        val zipBytes = ModularBackupArchiver.createBackupZipBytes(
            data = richData,
            selectedModules = BackupModule.entries.toSet(),
            exportDate = today
        )
        val parsedArchive = ModularBackupArchiver.inspectBackupBytes(zipBytes).getOrThrow()
        val restored = ModularBackupArchiver.applySelectiveImport(
            current = DefaultSeedData.createDefaultAppData(),
            archive = parsedArchive,
            selectedModules = setOf(BackupModule.NOTES, BackupModule.HOLIDAYS_SETTINGS),
            notesImportMode = NotesImportMode.REPLACE
        )
        assertTrue(restored.voiceAnnounce)
        assertEquals(BellChimeStyle.SOFT_CHIME.id, restored.chimeStyle)
        assertEquals("Argon", restored.customChimeTitle)
        assertEquals("teacher/period-timer", restored.githubRepo)
        assertEquals(1, restored.syllabus.size)
        assertEquals(3, restored.syllabus.first().chapters.size)
    }

    @Test
    fun check23_v2Onboarding_freshInstallDetectionAndRequiredStepGating() {
        // 1. Fresh install vs existing v1 upgrade detection
        assertTrue(OnboardingValidator.shouldShowOnStartup(savedOnboardingCompleted = null, hasExistingSavedAppData = false))
        assertFalse(OnboardingValidator.shouldShowOnStartup(savedOnboardingCompleted = null, hasExistingSavedAppData = true))
        assertFalse(OnboardingValidator.shouldShowOnStartup(savedOnboardingCompleted = true, hasExistingSavedAppData = false))
        assertTrue(OnboardingValidator.shouldShowOnStartup(savedOnboardingCompleted = false, hasExistingSavedAppData = true))

        // 2. Teacher name is optional on Step 2 and Finish Setup
        val baseWizard = OnboardingWizardState()
        val blankTeacher = defaultData.copy(teacher = "   ")
        assertTrue(OnboardingValidator.canAdvanceFromStep(OnboardingStep.TEACHER_PROFILE, blankTeacher, baseWizard))
        assertNull(OnboardingValidator.blockingReasonForStep(OnboardingStep.TEACHER_PROFILE, blankTeacher, baseWizard))

        val namedTeacher = defaultData.copy(teacher = "Mr. Verma")
        assertTrue(OnboardingValidator.canAdvanceFromStep(OnboardingStep.TEACHER_PROFILE, namedTeacher, baseWizard))
        assertNull(OnboardingValidator.blockingReasonForStep(OnboardingStep.TEACHER_PROFILE, namedTeacher, baseWizard))

        // 3. Timetable and Bell Timings required before advancing / finishing
        assertFalse(OnboardingValidator.canAdvanceFromStep(OnboardingStep.TIMETABLE, namedTeacher, baseWizard))
        assertFalse(OnboardingValidator.canAdvanceFromStep(OnboardingStep.BELL_TIMINGS, namedTeacher, baseWizard))
        assertFalse(OnboardingValidator.canFinishSetup(namedTeacher, baseWizard))

        val confirmedWizard = baseWizard.copy(timetableConfirmed = true, bellsConfirmed = true)
        assertTrue(OnboardingValidator.canAdvanceFromStep(OnboardingStep.TIMETABLE, namedTeacher, confirmedWizard))
        assertTrue(OnboardingValidator.canAdvanceFromStep(OnboardingStep.BELL_TIMINGS, namedTeacher, confirmedWizard))
        assertTrue(OnboardingValidator.canFinishSetup(blankTeacher.copy(labFreeEnabled = false), confirmedWizard))
        assertNull(
            OnboardingValidator.blockingReasonForStep(
                OnboardingStep.LAB_AND_FINISH,
                blankTeacher.copy(labFreeEnabled = false),
                confirmedWizard
            )
        )

        // 4. Computer Lab Free conditional requirement on Step 6
        val labOffData = namedTeacher.copy(labFreeEnabled = false, labTeacherTt = emptyMap())
        assertTrue(OnboardingValidator.canFinishSetup(labOffData, confirmedWizard))
        assertNull(OnboardingValidator.blockingReasonForStep(OnboardingStep.LAB_AND_FINISH, labOffData, confirmedWizard))

        val labOnMissingOtherTt = namedTeacher.copy(labFreeEnabled = true, labTeacherTt = emptyMap())
        assertFalse(OnboardingValidator.canFinishSetup(labOnMissingOtherTt, confirmedWizard))
        assertNotNull(OnboardingValidator.blockingReasonForStep(OnboardingStep.LAB_AND_FINISH, labOnMissingOtherTt, confirmedWizard))

        val labOnWithOtherTt = labOnMissingOtherTt.copy(
            labTeacherName = "Ms. Kapoor",
            labTeacherTt = mapOf("1" to listOf("COMPUTER 8A", "", "", "", "", "", "", ""))
        )
        assertTrue(OnboardingValidator.canFinishSetup(labOnWithOtherTt, confirmedWizard))
        assertNull(OnboardingValidator.blockingReasonForStep(OnboardingStep.LAB_AND_FINISH, labOnWithOtherTt, confirmedWizard))

        // 5. v2.0.N semantic version comparison in GitHubUpdateChecker
        assertTrue(GitHubUpdateChecker.isRemoteNewer("1.0.14", 14, "v2.0.15", 15))
        assertFalse(GitHubUpdateChecker.isRemoteNewer("2.0.15", 15, "v2.0.15", 15))
        assertTrue(GitHubUpdateChecker.isRemoteNewer("2.0.15", 15, "v2.0.16", 16))
    }

    @Test
    fun check24_alarmSyncFingerprint_skipsRedundantReschedulesAndDetectsChanges() {
        val day1 = LocalDate.of(2026, 12, 7)
        val day2 = LocalDate.of(2026, 12, 8)

        val fp1 = AlarmSyncFingerprint.compute(defaultData, day1, canScheduleExactAlarms = true)
        val fp1Repeat = AlarmSyncFingerprint.compute(defaultData, day1, canScheduleExactAlarms = true)

        // Identical schedule on same day skips AlarmManager storm
        assertEquals(fp1, fp1Repeat)
        assertFalse(AlarmSyncFingerprint.shouldRescheduleAlarms(fp1, fp1Repeat, force = false))
        assertTrue(AlarmSyncFingerprint.shouldRescheduleAlarms(null, fp1, force = false))
        assertTrue(AlarmSyncFingerprint.shouldRescheduleAlarms(fp1, fp1Repeat, force = true))

        // Non-alarm UI changes (theme, teacher name) do NOT invalidate alarms
        val uiOnlyChange = defaultData.copy(theme = "dark", teacher = "Ms. Roy")
        assertEquals(fp1, AlarmSyncFingerprint.compute(uiOnlyChange, day1, canScheduleExactAlarms = true))

        // Day rollover, exact-alarm permission change, mute toggle, lead time, or bell change MUST invalidate
        assertFalse(fp1 == AlarmSyncFingerprint.compute(defaultData, day2, canScheduleExactAlarms = true))
        assertFalse(fp1 == AlarmSyncFingerprint.compute(defaultData, day1, canScheduleExactAlarms = false))
        assertFalse(fp1 == AlarmSyncFingerprint.compute(defaultData.copy(mutedDate = "2026-12-07"), day1, canScheduleExactAlarms = true))
        assertFalse(fp1 == AlarmSyncFingerprint.compute(defaultData.copy(lead = 10), day1, canScheduleExactAlarms = true))
        assertFalse(fp1 == AlarmSyncFingerprint.compute(defaultData.copy(activeProfile = DefaultSeedData.WINTER_PRESET_NAME), day1, canScheduleExactAlarms = true))
        assertTrue(
            AlarmSyncFingerprint.shouldRescheduleAlarms(
                previousFingerprint = fp1,
                currentFingerprint = AlarmSyncFingerprint.compute(defaultData, day2, canScheduleExactAlarms = true)
            )
        )
    }

    @Test
    fun check25_ocrMultiBreakTimetableAndPeriod1BellRecovery() {
        // 1. Weekly Timetable OCR with TWO breaks: Food Break after Period 2 AND Launch/Lunch Break after Period 4
        //    Columns X: Day=50, P1=180, P2=280, FOOD_BREAK=370, P3=460, P4=560, LAUNCH=650, P5=740, P6=840, P7=940, P8=1040
        val colXs = listOf(180, 280, 460, 560, 740, 840, 940, 1040)
        val foodBreakX = 370
        val lunchBreakX = 650
        val pieces = mutableListOf<OcrBoxPiece>()

        // Header row (ordinal + time-bearing labels + both break headers)
        pieces.add(OcrBoxPiece("DAY", 20, 60, 90, 88))
        val headerLabels = listOf("1st 8:00", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th")
        headerLabels.forEachIndexed { idx, lbl ->
            val x = colXs[idx]
            pieces.add(OcrBoxPiece(lbl, x - 30, 60, x + 30, 88))
        }
        pieces.add(OcrBoxPiece("FOOD BREAK", foodBreakX - 30, 60, foodBreakX + 30, 88))
        pieces.add(OcrBoxPiece("LAUNCH", lunchBreakX - 30, 60, lunchBreakX + 30, 88))

        // Monday–Saturday rows
        val days = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")
        val mondayClasses = listOf("MATH 5A", "ENG 5B", "COMP 3A", "SCI 4A", "ART 2B", "LIB 5A", "HINDI 4B", "GAMES 3B")
        val verticalFood = listOf("F", "O", "O", "D", "B", "K")
        val verticalLunch = listOf("L", "U", "N", "C", "H", "L")

        days.forEachIndexed { dIdx, dayName ->
            val y = 140 + dIdx * 70
            pieces.add(OcrBoxPiece(dayName, 20, y, 110, y + 32))
            // Vertical letters inside both break columns (must NOT leak into Period 3, 5, 6, or 7!)
            pieces.add(OcrBoxPiece(verticalFood[dIdx], foodBreakX - 10, y, foodBreakX + 10, y + 32))
            pieces.add(OcrBoxPiece(verticalLunch[dIdx], lunchBreakX - 10, y, lunchBreakX + 10, y + 32))

            mondayClasses.forEachIndexed { pIdx, text ->
                val x = colXs[pIdx]
                val cellText = if (dIdx == 0) text else "SUB${dIdx + 1} ${pIdx + 1}A"
                pieces.add(OcrBoxPiece(cellText, x - 35, y, x + 35, y + 32))
            }
        }

        val ttResult = TimetableGridParser.parseOcrPieces(pieces)
        assertTrue("Expected multi-break timetable OCR to succeed: ${ttResult.errorMessage}", ttResult.success)
        assertEquals(mondayClasses, ttResult.grid["1"])
        assertTrue(ttResult.rawOcrLines.isNotEmpty())

        // Also verify pasted text with 2 break columns skips both Food Break and Lunch cleanly
        val pastedTwoBreaks = """
            DAY | I | II | FOOD BREAK | III | IV | LUNCH | V | VI | VII | VIII
            Monday | MATH 5A | ENG 5B | FOOD | COMP 3A | SCI 4A | LUNCH | ART 2B | LIB 5A | HINDI 4B | GAMES 3B
        """.trimIndent()
        val pastedResult = TimetableGridParser.parsePastedText(pastedTwoBreaks)
        assertTrue(pastedResult.success)
        assertEquals(mondayClasses, pastedResult.grid["1"])

        // 2. Bell Timings OCR: tightly spaced table header directly above Period 1 + "1." serial dot + OCR ';' + Food/Launch breaks
        val bellPieces = listOf(
            // Tight header sitting directly above Period 1 (must NOT swallow Period 1!)
            OcrTextPiece("S.NO", left = 10, top = 60, bottom = 84, right = 60),
            OcrTextPiece("PERIOD", left = 80, top = 60, bottom = 84, right = 180),
            OcrTextPiece("TIMING", left = 220, top = 60, bottom = 84, right = 360),

            // Assembly + Periods 1..8 with varied formats & Food Break + Launch Break
            OcrTextPiece("Assembly", left = 80, top = 92, bottom = 114, right = 175),
            OcrTextPiece("07:30 - 07:50", left = 220, top = 92, bottom = 114, right = 360),

            // Period 1 with "1." serial number + ";" OCR typo (previously broken by TIME_TOKEN_REGEX & header merge!)
            OcrTextPiece("1.", left = 10, top = 122, bottom = 144, right = 36),
            OcrTextPiece("1st Period", left = 80, top = 122, bottom = 144, right = 180),
            OcrTextPiece("07;50 - 08;30", left = 220, top = 122, bottom = 144, right = 360),

            OcrTextPiece("2.", left = 10, top = 152, bottom = 174, right = 36),
            OcrTextPiece("II Period", left = 80, top = 152, bottom = 174, right = 180),
            OcrTextPiece("08:30 - 09:10", left = 220, top = 152, bottom = 174, right = 360),

            OcrTextPiece("Food Break", left = 80, top = 182, bottom = 204, right = 185),
            OcrTextPiece("09:10 - 09:20", left = 220, top = 182, bottom = 204, right = 360),

            OcrTextPiece("3.", left = 10, top = 212, bottom = 234, right = 36),
            OcrTextPiece("Period 3", left = 80, top = 212, bottom = 234, right = 180),
            OcrTextPiece("09:20 - 10:00", left = 220, top = 212, bottom = 234, right = 360),

            OcrTextPiece("4.", left = 10, top = 242, bottom = 264, right = 36),
            OcrTextPiece("Fourth Period", left = 80, top = 242, bottom = 264, right = 195),
            OcrTextPiece("10:00 - 10:40", left = 220, top = 242, bottom = 264, right = 360),

            OcrTextPiece("Launch Break", left = 80, top = 272, bottom = 294, right = 195),
            OcrTextPiece("10:40 - 11:10", left = 220, top = 272, bottom = 294, right = 360),

            OcrTextPiece("5.", left = 10, top = 302, bottom = 324, right = 36),
            OcrTextPiece("V", left = 80, top = 302, bottom = 324, right = 110),
            OcrTextPiece("11:10 - 11:50", left = 220, top = 302, bottom = 324, right = 360),

            OcrTextPiece("6.", left = 10, top = 332, bottom = 354, right = 36),
            OcrTextPiece("P-6", left = 80, top = 332, bottom = 354, right = 120),
            OcrTextPiece("11:50 - 12:30", left = 220, top = 332, bottom = 354, right = 360),

            // Right-side label format
            OcrTextPiece("12:30 - 01:10", left = 80, top = 362, bottom = 384, right = 210),
            OcrTextPiece("7th Period", left = 230, top = 362, bottom = 384, right = 330),

            OcrTextPiece("8.", left = 10, top = 392, bottom = 414, right = 36),
            OcrTextPiece("01:10 - 01:50", left = 220, top = 392, bottom = 414, right = 360)
        )

        val bellResult = BellNoticeParser.parseOcrPieces(bellPieces)
        assertTrue("Expected bell OCR to succeed: ${bellResult.errorMessage}", bellResult.success)
        assertTrue(bellResult.rawOcrLines.isNotEmpty())
        val periodIndices = bellResult.slots.mapNotNull { it.k }.sorted()
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), periodIndices)
        // Period I start must be 07:50 (470 min), NOT skipped!
        assertEquals(7 * 60 + 50, bellResult.slots.first { it.k == 0 }.s)
        // Food Break is excluded by default (Snack/Food Break toggle is OFF) while Launch/Recess stays; enabling includes both
        assertTrue(bellResult.hasSnackBreakDetected)
        assertEquals(1, bellResult.slots.count { it.t == SlotType.RECESS })
        val withSnack = BellNoticeParser.withSnackBreakIncluded(bellResult, includeSnackBreak = true)
        assertEquals(2, withSnack.slots.count { it.t == SlotType.RECESS })

        // 3. Smart Period 1 recovery when Period 1's label is completely smudged/missing before Period 2
        val smudgedP1Text = """
            07:50 - 08:30
            2. 08:30 - 09:10
            3. 09:10 - 09:50
            4. 09:50 - 10:30
            Recess 10:30 - 11:00
            5. 11:00 - 11:40
            6. 11:40 - 12:20
            7. 12:20 - 01:00
            8. 01:00 - 01:40
        """.trimIndent()
        val recovered = BellNoticeParser.parseRawText(smudgedP1Text)
        assertTrue(recovered.success)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), recovered.slots.mapNotNull { it.k }.sorted())
        assertEquals(7 * 60 + 50, recovered.slots.first { it.k == 0 }.s)
    }

    @Test
    fun check26_dualChannelReleaseIsolation_v1DebugAndV2Stable() {
        // 1. Channel resolution & separate root manifest URLs
        assertEquals(UpdateChannel.DEBUG, UpdateChannel.fromId("debug"))
        assertEquals(UpdateChannel.STABLE, UpdateChannel.fromId("stable"))
        assertEquals(UpdateChannel.STABLE, UpdateChannel.fromId(null))

        assertEquals(
            "https://raw.githubusercontent.com/andysavegames/Periods-Tracker/main/version-debug.json",
            GitHubUpdateChecker.buildRawVersionJsonUrl("andysavegames/Periods-Tracker", "main", UpdateChannel.DEBUG)
        )
        assertEquals(
            "https://raw.githubusercontent.com/andysavegames/Periods-Tracker/main/version.json",
            GitHubUpdateChecker.buildRawVersionJsonUrl("andysavegames/Periods-Tracker", "main", UpdateChannel.STABLE)
        )

        // 2. Parse v1 Debug manifest vs v2 Stable manifest
        val debugManifestJson = """
            {
              "channel": "debug",
              "versionCode": 2,
              "versionName": "1.0.2",
              "tagName": "v1.0.2",
              "apkFileName": "PeriodTimer-Debug-v1.0.2.apk",
              "apkUrl": "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.2/PeriodTimer-Debug-v1.0.2.apk",
              "releaseNotes": "feat: test multi-break OCR"
            }
        """.trimIndent()
        val parsedDebug = GitHubUpdateChecker.parseVersionManifestJson(
            debugManifestJson,
            "andysavegames/Periods-Tracker",
            UpdateChannel.DEBUG
        ).getOrThrow()
        assertEquals(UpdateChannel.DEBUG, parsedDebug.channel)
        assertEquals("v1.0.2", parsedDebug.tagName)
        assertEquals("Period Timer Debug v1.0.2", parsedDebug.title)
        assertEquals("version-debug.json", parsedDebug.sourceLabel)
        assertTrue(GitHubUpdateChecker.isRemoteNewer("1.0.1", 1, parsedDebug.tagName, parsedDebug.remoteVersionCode))
        assertFalse(GitHubUpdateChecker.isRemoteNewer("1.0.2", 2, parsedDebug.tagName, parsedDebug.remoteVersionCode))

        // 3. GitHub /releases list filtering isolates pre-releases (v1 Debug) from stable releases (v2 Normal)
        val releasesListJson = """
            [
              {
                "tag_name": "v1.0.3",
                "name": "Period Timer Debug v1.0.3",
                "prerelease": true,
                "draft": false,
                "html_url": "https://github.com/andysavegames/Periods-Tracker/releases/tag/v1.0.3",
                "assets": [
                  {
                    "name": "PeriodTimer-Debug-v1.0.3.apk",
                    "browser_download_url": "https://github.com/andysavegames/Periods-Tracker/releases/download/v1.0.3/PeriodTimer-Debug-v1.0.3.apk"
                  }
                ]
              },
              {
                "tag_name": "v2.0.18",
                "name": "Period Timer v2.0.18",
                "prerelease": false,
                "draft": false,
                "html_url": "https://github.com/andysavegames/Periods-Tracker/releases/tag/v2.0.18",
                "assets": [
                  {
                    "name": "PeriodTimer-v2.0.18.apk",
                    "browser_download_url": "https://github.com/andysavegames/Periods-Tracker/releases/download/v2.0.18/PeriodTimer-v2.0.18.apk"
                  }
                ]
              }
            ]
        """.trimIndent()
        val debugPick = GitHubUpdateChecker.parseReleasesListJson(releasesListJson, UpdateChannel.DEBUG).getOrThrow()
        val stablePick = GitHubUpdateChecker.parseReleasesListJson(releasesListJson, UpdateChannel.STABLE).getOrThrow()
        assertEquals("v1.0.3", debugPick.tagName)
        assertEquals("PeriodTimer-Debug-v1.0.3.apk", debugPick.apkFileName)
        assertEquals("v2.0.18", stablePick.tagName)
        assertEquals("PeriodTimer-v2.0.18.apk", stablePick.apkFileName)
    }

    @Test
    fun check27_startupSerializationAndR8KeepRulesGuard() {
        // 1. Verify SharedMoshi cleanly round-trips startup stores
        val json = com.example.data.SharedMoshi.appDataAdapter.toJson(defaultData)
        val restored = com.example.data.SharedMoshi.appDataAdapter.fromJson(json)
        assertEquals(defaultData, restored)

        val draftState = com.example.data.NotesDraftStoreState()
        val draftRestored = com.example.data.SharedMoshi.notesDraftAdapter.fromJson(
            com.example.data.SharedMoshi.notesDraftAdapter.toJson(draftState)
        )
        assertEquals(draftState, draftRestored)

        val backupCfg = com.example.data.AutoBackupConfig()
        val backupRestored = com.example.data.SharedMoshi.autoBackupConfigAdapter.fromJson(
            com.example.data.SharedMoshi.autoBackupConfigAdapter.toJson(backupCfg)
        )
        assertEquals(backupCfg, backupRestored)

        // 2. Verify reflective no-arg instantiation of ML Kit ComponentRegistrars & WorkDatabase_Impl
        val reflectiveStartupClasses = listOf(
            "com.google.mlkit.common.internal.CommonComponentRegistrar",
            "com.google.mlkit.vision.common.internal.VisionCommonRegistrar",
            "com.google.mlkit.vision.text.internal.TextRegistrar",
            "androidx.work.impl.WorkDatabase_Impl"
        )
        reflectiveStartupClasses.forEach { className ->
            val cls = Class.forName(className)
            val ctor = cls.getDeclaredConstructor()
            assertNotNull("Expected no-arg constructor on $className", ctor)
        }

        // 3. Guard that proguard-rules.pro explicitly keeps constructors stripped by R8 Full Mode in v2.0.18
        val proguardFile = listOf(
            java.io.File("proguard-rules.pro"),
            java.io.File("app/proguard-rules.pro")
        ).firstOrNull { it.exists() }
        assertNotNull("proguard-rules.pro must exist", proguardFile)
        val rules = proguardFile!!.readText()
        assertTrue(rules.contains("com.google.firebase.components.ComponentRegistrar"))
        assertTrue(rules.contains("com.google.firebase.provider.FirebaseInitProvider"))
        assertTrue(rules.contains("com.google.firebase.ai.**"))
        assertTrue(rules.contains("com.google.firebase.appcheck.**"))
        assertTrue(rules.contains("com.google.android.recaptcha.**"))
        assertTrue(rules.contains("androidx.room.RoomDatabase"))
        assertTrue(rules.contains("androidx.work.impl.WorkDatabase_Impl"))
        assertTrue(rules.contains("androidx.versionedparcelable.VersionedParcelable"))
        assertTrue(rules.contains("kotlin.reflect.jvm.internal.ReflectionFactoryImpl"))

        val keepXml = listOf(
            java.io.File("src/main/res/raw/keep.xml"),
            java.io.File("app/src/main/res/raw/keep.xml")
        ).firstOrNull { it.exists() }
        assertNotNull("res/raw/keep.xml must exist to protect dynamic Firebase/reCAPTCHA resources under shrinkResources", keepXml)
        val keepText = keepXml!!.readText()
        assertTrue(keepText.contains("@string/recaptcha_site_key"))
        assertTrue(keepText.contains("@string/google_app_id"))
    }

    @Test
    fun check46_kvFourColumnBellNotice_recoversPeriodI_recess_andReadingTime() {
        // Simulates Image 3: KENDRIYA VIDYALAYA SECL CHIRIMIRI 4-column bell timing table
        // Including the realistic OCR failure mode where Period "I" is misread or dropped on the 07:50AM row
        fun piece(text: String, left: Int, top: Int, right: Int, bottom: Int) =
            OcrTextPiece(text = text, left = left, top = top, bottom = bottom, right = right)

        val pieces = listOf(
            piece("KENDRIYA VIDYALAYA SECL CHIRIMIRI", 100, 10, 620, 40),
            piece("BELL TIMING(W.E.F. 18/11/2026)", 160, 50, 560, 80),
            piece("TEACHER'S ARRIVAL : 07:15 AM", 160, 90, 560, 118),
            piece("STUDENT'S ARRIVAL : 07:20 AM", 160, 128, 560, 156),
            piece("MORNING ASSEMBLY : 07:30AM-07:50AM", 120, 166, 600, 196),
            piece("PERIOD", 40, 230, 150, 260),
            piece("TIMING", 360, 230, 500, 260),
            // Period I row with dropped/thin "I" token — must still be recovered as Period I (07:50-08:30)!
            piece("07:50AM", 200, 274, 340, 304),
            piece("TO", 410, 274, 460, 304),
            piece("08:30AM", 540, 274, 680, 304),
            // Period II
            piece("II", 80, 318, 115, 348),
            piece("08:30AM", 200, 318, 340, 348),
            piece("TO", 410, 318, 460, 348),
            piece("09:10AM", 540, 318, 680, 348),
            // Period III
            piece("III", 75, 362, 120, 392),
            piece("09:10AM", 200, 362, 340, 392),
            piece("TO", 410, 362, 460, 392),
            piece("9:50AM", 545, 362, 675, 392),
            // Period IV
            piece("IV", 78, 406, 118, 436),
            piece("9:50AM", 205, 406, 335, 436),
            piece("TO", 410, 406, 460, 436),
            piece("10:30AM", 540, 406, 680, 436),
            // RECESS
            piece("RECESS", 45, 450, 155, 480),
            piece("10:30AM", 200, 450, 340, 480),
            piece("TO", 410, 450, 460, 480),
            piece("11:00AM", 540, 450, 680, 480),
            // Period V
            piece("V", 85, 494, 110, 524),
            piece("11:00AM", 200, 494, 340, 524),
            piece("TO", 410, 494, 460, 524),
            piece("11:35AM", 540, 494, 680, 524),
            // Period VI
            piece("VI", 80, 538, 115, 568),
            piece("11:35AM", 200, 538, 340, 568),
            piece("TO", 410, 538, 460, 568),
            piece("12:10PM", 540, 538, 680, 568),
            // Period VII
            piece("VII", 75, 582, 120, 612),
            piece("12:10PM", 200, 582, 340, 612),
            piece("TO", 410, 582, 460, 612),
            piece("12:45PM", 540, 582, 680, 612),
            // Period VIII
            piece("VIII", 70, 626, 125, 656),
            piece("12:45PM", 200, 626, 340, 656),
            piece("TO", 410, 626, 460, 656),
            piece("01:20PM", 540, 626, 680, 656),
            // Reading time
            piece("READING TIME: 01:20PM TO 01:40PM", 120, 670, 620, 700)
        )
        val rowDividers = listOf(45, 85, 123, 161, 210, 267, 311, 355, 399, 443, 487, 531, 575, 619, 663, 708)

        val result = BellNoticeParser.parseOcrPieces(
            pieces = pieces,
            includeSnackBreak = false,
            horizontalDividers = rowDividers
        )
        assertTrue("Expected successful KV bell parse: ${result.errorMessage}", result.success)
        assertEquals(11, result.slots.size)

        val assembly = result.slots.first { it.t == SlotType.ASSEMBLY }
        assertEquals(7 * 60 + 30, assembly.s)
        assertEquals(7 * 60 + 50, assembly.e)

        val periods = result.slots.filter { it.t == SlotType.PERIOD }.sortedBy { it.k }
        assertEquals(8, periods.size)
        assertEquals(0, periods[0].k)
        assertEquals(7 * 60 + 50, periods[0].s)
        assertEquals(8 * 60 + 30, periods[0].e)
        assertEquals(7, periods[7].k)
        assertEquals(12 * 60 + 45, periods[7].s)
        assertEquals(13 * 60 + 20, periods[7].e)

        val recess = result.slots.first { it.t == SlotType.RECESS }
        assertEquals(10 * 60 + 30, recess.s)
        assertEquals(11 * 60, recess.e)

        val reading = result.slots.first { it.t == SlotType.READING }
        assertEquals(13 * 60 + 20, reading.s)
        assertEquals(13 * 60 + 40, reading.e)
    }

    @Test
    fun check47_snackAndFoodBreak_defaultOff_neverPeriod_andLiveToggleWorks() {
        assertFalse("AppData.snackBreakEnabled must default to false", AppData().snackBreakEnabled)

        val noticeText = """
            MORNING ASSEMBLY 07:30AM - 07:50AM
            PERIOD I 07:50AM - 08:30AM
            PERIOD II 08:30AM - 09:10AM
            SNACK / BREAKFAST BREAK 09:10AM - 09:20AM
            PERIOD III 09:20AM - 10:00AM
            PERIOD IV 10:00AM - 10:40AM
            FOOD BREAK 10:40AM - 10:50AM
            RECESS 10:50AM - 11:20AM
            PERIOD V 11:20AM - 11:55AM
            PERIOD VI 11:55AM - 12:30PM
            PERIOD VII 12:30PM - 01:05PM
            PERIOD VIII 01:05PM - 01:40PM
        """.trimIndent()

        // Default OFF: snack & food breaks are excluded and NEVER treated as teaching periods
        val offResult = BellNoticeParser.parseRawText(noticeText, includeSnackBreak = false)
        assertTrue(offResult.success)
        assertTrue("Should flag that snack/food breaks were detected", offResult.hasSnackBreakDetected)
        assertFalse(offResult.includeSnackBreak)

        val offPeriods = offResult.slots.filter { it.t == SlotType.PERIOD }
        assertEquals("Exactly 8 teaching periods I..VIII", 8, offPeriods.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), offPeriods.map { it.k })
        assertTrue(
            "Snack / Food break must be excluded when toggle is OFF",
            offResult.slots.none { BellNoticeParser.isSnackOrFoodBreakSlot(it) }
        )
        assertTrue(
            "Main Recess must still be present when snack toggle is OFF",
            offResult.slots.any { it.t == SlotType.RECESS && !BellNoticeParser.isSnackOrFoodBreakSlot(it) }
        )

        // Live toggle ON via withSnackBreakIncluded: snack & food breaks appear as RECESS (never PERIOD!)
        val onResult = BellNoticeParser.withSnackBreakIncluded(offResult, includeSnackBreak = true)
        assertTrue(onResult.includeSnackBreak)
        val onSnackSlots = onResult.slots.filter { BellNoticeParser.isSnackOrFoodBreakSlot(it) }
        assertEquals(2, onSnackSlots.size)
        assertTrue(onSnackSlots.all { it.t == SlotType.RECESS && it.k == null })
        assertEquals(8, onResult.slots.count { it.t == SlotType.PERIOD })
    }

    @Test
    fun check48_tableGridDetector_andBorderLockedTimetableParsing_withVerticalLunchColumn() {
        // Build synthetic 500x260 luminance image of a 10-column (DAY, I, II, III, IV, LUNCH, V, VI, VII, VIII) x 7-row table
        val w = 500
        val h = 260
        val luma = IntArray(w * h) { 245 } // white paper background

        // Column X borders: DAY(10..70), I(70..115), II(115..160), III(160..205), IV(205..250), LUNCH(250..278), V(278..328), VI(328..378), VII(378..428), VIII(428..488)
        val vLines = listOf(10, 70, 115, 160, 205, 250, 278, 328, 378, 428, 488)
        // Row Y borders: Header(20..50), Mon(50..82), Tue(82..114), Wed(114..146), Thu(146..178), Fri(178..210), Sat(210..242)
        val hLines = listOf(20, 50, 82, 114, 146, 178, 210, 242)

        // Draw vertical borders
        for (x in vLines) {
            for (y in hLines.first()..hLines.last()) {
                luma[y * w + x] = 30
                if (x + 1 < w) luma[y * w + x + 1] = 30
            }
        }
        // Draw horizontal borders (skip interior horizontal lines inside LUNCH column 250..278!)
        for ((rIdx, y) in hLines.withIndex()) {
            val isOuter = (rIdx == 0 || rIdx == hLines.lastIndex)
            for (x in vLines.first()..vLines.last()) {
                if (!isOuter && x in 252..276) continue
                luma[y * w + x] = 30
                if (y + 1 < h) luma[(y + 1) * w + x] = 30
            }
        }

        val detected = TableGridDetector.detectFromLuminance(w, h, luma)
        assertTrue("Expected usable timetable columns, got ${detected.verticalLines}", detected.hasUsableTimetableColumns)
        assertTrue("Expected usable timetable rows, got ${detected.horizontalLines}", detected.hasUsableTimetableRows)
        assertEquals(11, detected.verticalLines.size)
        assertEquals(8, detected.horizontalLines.size)

        // Verify LUNCH column (interval index 5: 250..278) has low interior horizontal coverage
        assertTrue(
            "Merged LUNCH column coverage should be < 0.35, was ${detected.columnInternalHorizontalCoverage[5]}",
            detected.columnInternalHorizontalCoverage[5] < 0.35f
        )

        // Now feed OCR boxes positioned inside those exact cells (matching Image 1's layout!)
        fun box(text: String, colIdx: Int, rowIdx: Int, subLine: Int = 0): OcrBoxPiece {
            val x1 = vLines[colIdx] + 4
            val x2 = vLines[colIdx + 1] - 4
            val yTop = hLines[rowIdx] + 4 + subLine * 12
            return OcrBoxPiece(text, x1, yTop, x2, yTop + 10)
        }

        val ocrPieces = listOf(
            OcrBoxPiece("COMPUTER INSTRUCTOR", 12, 2, 180, 16),
            // Header row (rowIdx = 0)
            box("DAY", 0, 0),
            box("I", 1, 0), box("II", 2, 0), box("III", 3, 0), box("IV", 4, 0),
            box("V", 6, 0), box("VI", 7, 0), box("VII", 8, 0), box("VIII", 9, 0),
            // Vertical LUNCH letters in column 5
            OcrBoxPiece("L", 260, 88, 270, 100),
            OcrBoxPiece("U", 260, 110, 270, 122),
            OcrBoxPiece("N", 260, 132, 270, 144),
            OcrBoxPiece("C", 260, 154, 270, 166),
            OcrBoxPiece("H", 260, 176, 270, 188),
            // Monday (rowIdx = 1)
            box("MONDAY", 0, 1),
            box("COMPUTER", 2, 1, 0), box("5A", 2, 1, 1),
            box("ART", 3, 1, 0), box("2B", 3, 1, 1),
            box("COMPUTER", 4, 1, 0), box("3A", 4, 1, 1),
            box("COMPUTER", 7, 1, 0), box("4A", 7, 1, 1),
            box("ART", 8, 1, 0), box("1B", 8, 1, 1),
            box("LIBRARY", 9, 1, 0), box("5A", 9, 1, 1),
            // Tuesday (rowIdx = 2)
            box("TUESDAY", 0, 2),
            box("COMPUTER", 1, 2, 0), box("3B", 1, 2, 1),
            box("COMPUTER", 2, 2, 0), box("4B", 2, 2, 1),
            box("LIBRARY", 3, 2, 0), box("5B", 3, 2, 1),
            box("COMPUTER", 4, 2, 0), box("5B", 4, 2, 1),
            box("ART", 7, 2, 0), box("2B", 7, 2, 1),
            box("VE", 9, 2, 0), box("6A", 9, 2, 1),
            // Saturday (rowIdx = 6)
            box("SATURDAY", 0, 6),
            box("CLA", 1, 6, 0), box("3A", 1, 6, 1),
            box("LIBRARY", 3, 6, 0), box("1B", 3, 6, 1),
            box("COMPUTER", 4, 6, 0), box("3A", 4, 6, 1),
            box("ART", 6, 6, 0), box("3A", 6, 6, 1),
            box("ART", 7, 6, 0), box("4A", 7, 6, 1),
            box("LIBRARY", 9, 6, 0), box("1A", 9, 6, 1)
        )

        val parsed = TimetableGridParser.parseOcrPieces(ocrPieces, detected)
        assertTrue("Expected successful border-locked parse: ${parsed.errorMessage}", parsed.success)
        assertEquals("COMPUTER INSTRUCTOR", parsed.detectedHeaderTitle)

        // Monday: [free, COMPUTER 5A, ART 2B, COMPUTER 3A, free, COMPUTER 4A, ART 1B, LIBRARY 5A]
        val mon = parsed.grid["1"]!!
        assertEquals("", mon[0])
        assertEquals("COMPUTER 5A", mon[1])
        assertEquals("ART 2B", mon[2])
        assertEquals("COMPUTER 3A", mon[3])
        assertEquals("", mon[4])
        assertEquals("COMPUTER 4A", mon[5])
        assertEquals("ART 1B", mon[6])
        assertEquals("LIBRARY 5A", mon[7])

        // Tuesday: [COMPUTER 3B, COMPUTER 4B, LIBRARY 5B, COMPUTER 5B, free, ART 2B, free, VE 6A]
        val tue = parsed.grid["2"]!!
        assertEquals("COMPUTER 3B", tue[0])
        assertEquals("COMPUTER 4B", tue[1])
        assertEquals("LIBRARY 5B", tue[2])
        assertEquals("COMPUTER 5B", tue[3])
        assertEquals("", tue[4])
        assertEquals("ART 2B", tue[5])
        assertEquals("", tue[6])
        assertEquals("VE 6A", tue[7])

        // Saturday: [CLA 3A, free, LIBRARY 1B, COMPUTER 3A, ART 3A, ART 4A, free, LIBRARY 1A]
        val sat = parsed.grid["6"]!!
        assertEquals("CLA 3A", sat[0])
        assertEquals("", sat[1])
        assertEquals("LIBRARY 1B", sat[2])
        assertEquals("COMPUTER 3A", sat[3])
        assertEquals("ART 3A", sat[4])
        assertEquals("ART 4A", sat[5])
        assertEquals("", sat[6])
        assertEquals("LIBRARY 1A", sat[7])
    }

    @Test
    fun check49_geminiVisionJsonParsers_timetableAndBellWithSnackBreakToggle() {
        val ttJson = """
            {
              "teacherTitle": "COMPUTER INSTRUCTOR",
              "monday": ["", "COMPUTER 5A", "ART 2B", "COMPUTER 3A", "", "COMPUTER 4A", "ART 1B", "LIBRARY 5A"],
              "tuesday": ["COMPUTER 3B", "COMPUTER 4B", "LIBRARY 5B", "COMPUTER 5B", "LUNCH", "ART 2B", "", "VE 6A"],
              "wednesday": ["COMPUTER 3B", "COMPUTER 5A", "", "LIBRARY 3B", "ART 3A", "LIBRARY 5A", "ART 4B", ""],
              "thursday": ["", "ART 1A", "COMPUTER 5B", "", "LIBRARY 1B", "COMPUTER 4B", "ART 2A", "VE 6B"],
              "friday": ["", "LIBRARY 3A", "ART 1A", "", "ART 1B", "COMPUTER 4A", "GAMES 3A", ""],
              "saturday": ["CLA 3A", "", "LIBRARY 1B", "COMPUTER 3A", "ART 3A", "ART 4A", "", "LIBRARY 1A"],
              "warnings": ["Wednesday Period IV has handwritten 3B correction"]
            }
        """.trimIndent()

        val ttParsed = GeminiVisionScanner.parseTimetableAiJson(ttJson, rotationDegrees = 270)
        assertTrue(ttParsed.success)
        assertEquals("AI Vision", ttParsed.scanEngineLabel)
        assertEquals(270, ttParsed.appliedRotationDegrees)
        assertEquals("COMPUTER INSTRUCTOR", ttParsed.detectedHeaderTitle)
        assertEquals("COMPUTER 5A", ttParsed.grid["1"]!![1])
        assertEquals("", ttParsed.grid["2"]!![4]) // LUNCH stripped cleanly
        assertEquals("LIBRARY 3B", ttParsed.grid["3"]!![3]) // handwritten correction preserved
        assertEquals("LIBRARY 1A", ttParsed.grid["6"]!![7])

        val bellJson = """
            {
              "suggestedName": "18 Nov (7:30 AM)",
              "slots": [
                {"name": "Morning assembly", "category": "assembly", "periodNumber": 0, "start24h": "07:30", "end24h": "07:50"},
                {"name": "I", "category": "period", "periodNumber": 1, "start24h": "07:50", "end24h": "08:30"},
                {"name": "Snack / Food break", "category": "snack_break", "periodNumber": 0, "start24h": "09:10", "end24h": "09:20"},
                {"name": "Recess / Lunch", "category": "recess", "periodNumber": 0, "start24h": "10:30", "end24h": "11:00"},
                {"name": "Reading time", "category": "reading", "periodNumber": 0, "start24h": "13:20", "end24h": "13:40"}
              ],
              "warnings": []
            }
        """.trimIndent()

        val offResult = GeminiVisionScanner.parseBellAiJson(bellJson, includeSnackBreak = false)
        assertTrue(offResult.success)
        assertTrue(offResult.hasSnackBreakDetected)
        assertFalse(offResult.includeSnackBreak)
        assertEquals(4, offResult.slots.size)
        assertTrue(offResult.slots.none { BellNoticeParser.isSnackOrFoodBreakSlot(it) })

        val onResult = BellNoticeParser.withSnackBreakIncluded(offResult, includeSnackBreak = true)
        assertEquals(5, onResult.slots.size)
        val snackSlot = onResult.slots.first { BellNoticeParser.isSnackOrFoodBreakSlot(it) }
        assertEquals(SlotType.RECESS, snackSlot.t)
        assertNull(snackSlot.k)
    }

    @Test
    fun check48_timetableOcr_evenOnlyHeadersAndSerifRomansDoNotSkipOddColumns() {
        // Reproduces the exact user report on an 1800px wide photo where only even headers
        // (II, IV, VI, VIII) are clean while odd headers (I, III, V, VII) are missing or serif-corrupted.
        val colCentersX = listOf(280, 460, 640, 820, 1110, 1290, 1470, 1650) // 180px stride + LUNCH at 965
        val lunchX = 965
        val dayYs = listOf(260, 380, 500, 620, 740, 860)
        val dayNames = listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")

        fun box(text: String, cx: Int, cy: Int, w: Int = 110, h: Int = 26) =
            OcrBoxPiece(text, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)

        // Case A: Odd headers I, III, V, VII completely missing from OCR (ONLY II, IV, VI, VIII exist!)
        val piecesEvenOnly = mutableListOf(
            box("COMPUTER INSTRUCTOR", 260, 45, 280, 28),
            box("DAY", 105, 145, 80, 26),
            box("II", colCentersX[1], 145, 36, 26),
            box("IV", colCentersX[3], 145, 40, 26),
            box("VI", colCentersX[5], 145, 40, 26),
            box("VIII", colCentersX[7], 145, 58, 26),
            // Vertical LUNCH letters
            box("L", lunchX, 340, 22, 24),
            box("U", lunchX, 440, 22, 24),
            box("N", lunchX, 540, 22, 24),
            box("C", lunchX, 640, 22, 24),
            box("H", lunchX, 740, 22, 24)
        )
        dayNames.forEachIndexed { idx, name ->
            piecesEvenOnly.add(box(name, 105, dayYs[idx], 130, 26))
        }
        // Populate ALL 8 columns across the user's real weekly timetable layout
        val expected = mapOf(
            0 to listOf("", "COMPUTER 5A", "ART 2B", "COMPUTER 3A", "", "COMPUTER 4A", "ART 1B", "LIBRARY 5A"),
            1 to listOf("COMPUTER 3B", "COMPUTER 4B", "LIBRARY 5B", "COMPUTER 5B", "", "ART 2B", "", "VE 6A"),
            2 to listOf("COMPUTER 3B", "COMPUTER 5A", "", "LIBRARY 3B", "ART 3A", "LIBRARY 5A", "ART 4B", ""),
            3 to listOf("", "ART 1A", "COMPUTER 5B", "", "LIBRARY 1B", "COMPUTER 4B", "ART 2A", "VE 6B"),
            4 to listOf("", "LIBRARY 3A", "ART 1A", "", "ART 1B", "COMPUTER 4A", "GAMES 3A", ""),
            5 to listOf("CLA 3A", "", "LIBRARY 1B", "COMPUTER 3A", "ART 3A", "ART 4A", "", "LIBRARY 1A")
        )
        expected.forEach { (dIdx, row) ->
            row.forEachIndexed { pIdx, cell ->
                if (cell.isNotEmpty()) {
                    val parts = cell.split(" ")
                    piecesEvenOnly.add(box(parts[0], colCentersX[pIdx], dayYs[dIdx] - 14, 105, 22))
                    piecesEvenOnly.add(box(parts[1], colCentersX[pIdx], dayYs[dIdx] + 16, 46, 22))
                }
            }
        }

        val expectedCount = expected.values.sumOf { row -> row.count { it.isNotEmpty() } }
        assertEquals(35, expectedCount)

        val parsedEvenOnly = TimetableGridParser.parseOcrPieces(piecesEvenOnly, detectedGrid = null)
        assertTrue(parsedEvenOnly.success)
        assertEquals(expectedCount, parsedEvenOnly.detectedClassCount)
        for (dIdx in 0..5) {
            assertEquals("Day ${dIdx + 1} mismatch", expected[dIdx], parsedEvenOnly.grid[(dIdx + 1).toString()])
        }

        // Case B: Serif OCR confusions for odd headers ("l", "IIl", "VIl", "VIIl") + vertical "L" for LUNCH
        val piecesSerif = piecesEvenOnly.toMutableList().apply {
            add(box("l", colCentersX[0], 145, 18, 26))
            add(box("IIl", colCentersX[2], 145, 44, 26))
            add(box("V", colCentersX[4], 145, 28, 26))
            add(box("VIl", colCentersX[6], 145, 48, 26))
        }
        val parsedSerif = TimetableGridParser.parseOcrPieces(piecesSerif, detectedGrid = null)
        assertTrue(parsedSerif.success)
        assertEquals(expectedCount, parsedSerif.detectedClassCount)
        assertTrue(parsedSerif.warnings.isEmpty())
        for (dIdx in 0..5) {
            assertEquals("Serif Day ${dIdx + 1} mismatch", expected[dIdx], parsedSerif.grid[(dIdx + 1).toString()])
        }
    }

    @Test
    fun check49_tableGridDetector_tiltedBordersAndDoubleColumnBisection() {
        // 1. Gently tilted (~1.3°) synthetic table grid must still detect vertical & horizontal borders
        val w = 440
        val h = 240
        val luma = IntArray(w * h) { 235 }
        val trueSlope = 0.022f
        val trueV = listOf(12, 74, 114, 154, 194, 234, 260, 300, 340, 380, 420)
        val trueH = listOf(18, 50, 80, 110, 140, 170, 200, 230)

        for (vx in trueV) {
            for (y in 18..230) {
                val x = (vx + (y - h / 2f) * trueSlope).toInt().coerceIn(0, w - 1)
                luma[y * w + x] = 35
            }
        }
        for (hy in trueH) {
            for (x in 12..420) {
                val y = (hy - (x - w / 2f) * trueSlope).toInt().coerceIn(0, h - 1)
                luma[y * w + x] = 35
            }
        }

        val detected = TableGridDetector.detectFromLuminance(w, h, luma)
        assertTrue("Expected >= 9 tilted vertical borders, got ${detected.verticalLines.size}", detected.verticalLines.size >= 9)
        assertTrue("Expected >= 7 tilted horizontal borders, got ${detected.horizontalLines.size}", detected.horizontalLines.size >= 7)

        // 2. Border-locked parser must bisect a 2x-wide column caused by a single missed vertical line
        // Full 11 vertical lines minus the border between Period II and Period III (x = 550)
        val gridWithMissedLine = DetectedTableGrid(
            width = 1800,
            height = 960,
            verticalLines = listOf(20, 190, 370, 730, 910, 1020, 1200, 1380, 1560, 1740), // 370..730 is 2x wide!
            horizontalLines = listOf(100, 190, 310, 430, 550, 670, 790, 910),
            columnInternalHorizontalCoverage = listOf(1f, 1f, 1f, 1f, 0f, 1f, 1f, 1f, 1f)
        )
        fun cellBox(text: String, cx: Int, cy: Int) = OcrBoxPiece(text, cx - 40, cy - 12, cx + 40, cy + 12)
        val pieces = listOf(
            cellBox("DAY", 105, 145),
            cellBox("I", 280, 145),
            cellBox("II", 460, 145),
            cellBox("III", 640, 145),
            cellBox("IV", 820, 145),
            cellBox("V", 1110, 145),
            cellBox("VI", 1290, 145),
            cellBox("VII", 1470, 145),
            cellBox("VIII", 1650, 145),
            cellBox("MONDAY", 105, 250),
            cellBox("COMPUTER 5A", 460, 250),
            cellBox("ART 2B", 640, 250),
            cellBox("COMPUTER 3A", 820, 250),
            cellBox("LIBRARY 5A", 1650, 250),
            cellBox("TUESDAY", 105, 370),
            cellBox("COMPUTER 3B", 280, 370),
            cellBox("COMPUTER 4B", 460, 370),
            cellBox("LIBRARY 5B", 640, 370),
            cellBox("VE 6A", 1650, 370),
            cellBox("WEDNESDAY", 105, 490),
            cellBox("ART 3A", 1110, 490),
            cellBox("THURSDAY", 105, 610),
            cellBox("ART 1A", 460, 610),
            cellBox("COMPUTER 5B", 640, 610),
            cellBox("FRIDAY", 105, 730),
            cellBox("GAMES 3A", 1470, 730),
            cellBox("SATURDAY", 105, 850),
            cellBox("CLA 3A", 280, 850)
        )

        val bisectedResult = TimetableGridParser.parseOcrPieces(pieces, gridWithMissedLine)
        assertTrue(bisectedResult.success)
        assertEquals("COMPUTER 5A", bisectedResult.grid["1"]!![1])
        assertEquals("ART 2B", bisectedResult.grid["1"]!![2])
        assertEquals("COMPUTER 3A", bisectedResult.grid["1"]!![3])
        assertEquals("LIBRARY 5A", bisectedResult.grid["1"]!![7])
        assertEquals("COMPUTER 3B", bisectedResult.grid["2"]!![0])
        assertEquals("COMPUTER 4B", bisectedResult.grid["2"]!![1])
        assertEquals("LIBRARY 5B", bisectedResult.grid["2"]!![2])
        assertEquals("ART 3A", bisectedResult.grid["3"]!![4])
        assertEquals("GAMES 3A", bisectedResult.grid["5"]!![6])
        assertEquals("CLA 3A", bisectedResult.grid["6"]!![0])
    }

    @Test
    fun check50_sidewaysCroppedTopBorder_mergedDayAndPeriodI_tiltedHeader_andSmartTypoCleanup() {
        // Reproduces exact v1.0.3 sideways-photo failure:
        // 1) Topmost border above DAY|I..VIII missed (hLines starts at MONDAY top = 190)
        // 2) Vertical border between DAY and Period I missed (20..370 holds BOTH DAY and Period I)
        // 3) Slightly tilted header ("INSTRUCTOR" 2px higher than "COMPUTER")
        // 4) Small-text OCR garbles ("COMPUTER SB", "LIBRARY IB", "ART ZB", "COMPUTER 34", "GAMES JA", "BRARY", "COMPU'TER", "JART 3A", lone "H")
        val croppedSidewaysGrid = DetectedTableGrid(
            width = 1800,
            height = 960,
            verticalLines = listOf(20, 370, 550, 730, 910, 1020, 1200, 1380, 1560, 1740),
            horizontalLines = listOf(190, 310, 430, 550, 670, 790, 910),
            columnInternalHorizontalCoverage = listOf(1f, 1f, 1f, 1f, 0f, 1f, 1f, 1f, 1f)
        )
        fun b(text: String, cx: Int, cy: Int, w: Int = 84, h: Int = 24) =
            OcrBoxPiece(text, cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)

        val pieces = listOf(
            // Tilted title line where right word is 2px higher than left word
            b("COMPUTER", 120, 52, 130, 24),
            b("INSTRUCTOR", 275, 50, 145, 24),
            // Virtual header band above hLines[0] = 190
            b("DAY", 95, 145, 70, 24),
            b("I", 280, 145, 24, 24),
            b("II", 460, 145, 32, 24),
            b("III", 640, 145, 42, 24),
            b("IV", 820, 145, 36, 24),
            b("V", 1110, 145, 28, 24),
            b("VI", 1290, 145, 36, 24),
            b("VII", 1470, 145, 44, 24),
            b("VIII", 1650, 145, 54, 24),
            // Day rows + Period I inside 20..370 + Periods II..VIII + vertical LUNCH
            b("MONDAY", 95, 250, 110, 24),
            b("COMPUTER 5A", 460, 250),
            b("ART 2B", 640, 250),
            b("COMPUTER 3A", 820, 250),
            b("COMPU'TER 4A", 1290, 250),
            b("ART 1B", 1470, 250),
            b("LIBRARY 5A", 1650, 250),

            b("TUESDAY", 95, 370, 110, 24),
            b("COMPUTER 3B", 280, 370),
            b("COMPUTER 4B", 460, 370),
            b("BRARY 5B", 640, 370),
            b("COMPUTER SB", 820, 370),
            b("L", 965, 370, 20, 22),
            b("ART ZB", 1290, 370),
            b("VE 6A", 1650, 370),

            b("WEDNESDAY", 95, 490, 118, 24),
            b("COMPUTER 3B", 280, 490),
            b("COMPUTER 5A", 460, 490),
            b("LIBRARY 3B", 820, 490),
            b("U", 965, 490, 20, 22),
            b("JART 3A", 1110, 490),
            b("LIBRARY 5A", 1290, 490),
            b("ART 4B", 1470, 490),

            b("THURSDAY", 95, 610, 112, 24),
            b("ART 1A", 460, 610),
            b("COMPUTER SB", 640, 610),
            b("H", 820, 610, 20, 22), // stray vertical LUNCH bleed into free Period IV cell
            b("N", 965, 610, 20, 22),
            b("LIBRARY IB", 1110, 610),
            b("COMPUTER 4B", 1290, 610),
            b("ART 2A", 1470, 610),
            b("VE 68", 1650, 610),

            b("FRIDAY", 95, 730, 96, 24),
            b("LIBRARY 3A", 460, 730),
            b("ART 1A", 640, 730),
            b("C", 965, 730, 20, 22),
            b("ART IB", 1110, 730),
            b("COMPUTER 4A", 1290, 730),
            b("GAMES JA", 1470, 730),

            b("SATURDAY", 95, 850, 112, 24),
            b("CLA 3A", 280, 850),
            b("LIBRARY 1B", 640, 850),
            b("COMPUTER 34", 820, 850),
            b("H", 965, 850, 20, 22),
            b("ART 3A", 1110, 850),
            b("ART 4A", 1290, 850),
            b("LIBRARY 1A", 1650, 850)
        )

        val res = TimetableGridParser.parseOcrPieces(pieces, croppedSidewaysGrid)
        assertTrue(res.success)
        // Header title must NOT flip to "INSTRUCTOR COMPUTER"
        assertEquals("COMPUTER INSTRUCTOR", res.detectedHeaderTitle)
        // Period I must NOT be dropped, and Period VIII must NOT be empty!
        assertEquals("COMPUTER 3B", res.grid["2"]!![0])
        assertEquals("COMPUTER 3B", res.grid["3"]!![0])
        assertEquals("CLA 3A", res.grid["6"]!![0])
        assertEquals("COMPUTER 5A", res.grid["1"]!![1])
        assertEquals("LIBRARY 5A", res.grid["1"]!![7])
        assertEquals("VE 6A", res.grid["2"]!![7])
        assertEquals("VE 6B", res.grid["4"]!![7])
        assertEquals("LIBRARY 1A", res.grid["6"]!![7])
        // Smart school OCR typo cleanup & stray "H" bleed removal
        assertEquals("COMPUTER 4A", res.grid["1"]!![5])
        assertEquals("LIBRARY 5B", res.grid["2"]!![2])
        assertEquals("COMPUTER 5B", res.grid["2"]!![3])
        assertEquals("ART 2B", res.grid["2"]!![5])
        assertEquals("ART 3A", res.grid["3"]!![4])
        assertEquals("COMPUTER 5B", res.grid["4"]!![2])
        assertEquals("", res.grid["4"]!![3]) // lone "H" bleed stripped!
        assertEquals("LIBRARY 1B", res.grid["4"]!![4])
        assertEquals("ART 1B", res.grid["5"]!![4])
        assertEquals("GAMES 3A", res.grid["5"]!![6])
        assertEquals("COMPUTER 3A", res.grid["6"]!![3])
    }

    @Test
    fun check51_indianClass1To12SubjectCatalog_fuzzyRepairShortCodesAndSuggestions() {
        // 1. Short-code preservation across Classes 1–12
        assertEquals("VE 6A", TimetableGridParser.normalizeCellText("VE 6A"))
        assertEquals("CI 5A", TimetableGridParser.normalizeCellText("CI 5A"))
        assertEquals("SST 8B", TimetableGridParser.normalizeCellText("SST 8B"))
        assertEquals("CS 11A", TimetableGridParser.normalizeCellText("CS 11A"))
        assertEquals("IP 12B", TimetableGridParser.normalizeCellText("IP 12B"))
        assertEquals("PHE 10A", TimetableGridParser.normalizeCellText("PHE 10A"))
        assertEquals("CLA 3A", TimetableGridParser.normalizeCellText("CLA 3A"))

        // 2. Fuzzy OCR typo recovery on subjects & Class 1–12 sections
        assertEquals("LIBRARY 5B", TimetableGridParser.normalizeCellText("BRARY SB"))
        assertEquals("COMPUTER 4B", TimetableGridParser.normalizeCellText("COMPUTFR 4B"))
        assertEquals("LIBRARY 1B", TimetableGridParser.normalizeCellText("LRI IB"))
        assertEquals("ART 3A", TimetableGridParser.normalizeCellText("RTA 3A"))
        assertEquals("SST 8B", TimetableGridParser.normalizeCellText("5ST 8B"))
        assertEquals("EVS 3A", TimetableGridParser.normalizeCellText("EV5 3A"))
        assertEquals("VE 6A", TimetableGridParser.normalizeCellText("V3 6A"))
        assertEquals("CI 5A", TimetableGridParser.normalizeCellText("C1 5A"))
        assertEquals("PHY 12A", TimetableGridParser.normalizeCellText("PHY I2A"))
        assertEquals("ECO 10B", TimetableGridParser.normalizeCellText("ECO 1OB"))
        assertEquals("CHEM 12B", TimetableGridParser.normalizeCellText("CHEM XIIB"))
        assertEquals("SCIENCE 7B", TimetableGridParser.normalizeCellText("SCIFNCE 7B"))

        // 3. Safe fallback for custom school duties (never mangled into unrelated subjects)
        assertEquals("GATE DUTY", TimetableGridParser.normalizeCellText("GATE DUTY"))
        assertEquals("HOUSE MEET", TimetableGridParser.normalizeCellText("HOUSE MEET"))

        // 4. Quick-tap suggestions & two-field Subject + Class split/combine
        val veSuggestions = com.example.domain.IndianSchoolSubjectCatalog.suggestSubjects("ve")
        assertEquals("VE", veSuggestions.first().code)
        assertTrue(veSuggestions.first().fullName.contains("Vocational", ignoreCase = true))

        val ciSuggestions = com.example.domain.IndianSchoolSubjectCatalog.suggestSubjects("ci")
        assertEquals("CI", ciSuggestions.first().code)
        assertTrue(ciSuggestions.first().fullName.contains("Computer", ignoreCase = true))

        val vocSuggestions = com.example.domain.IndianSchoolSubjectCatalog.suggestSubjects("vocational")
        assertTrue(vocSuggestions.any { it.code == "VE" })

        assertEquals("VE" to "6A", com.example.domain.IndianSchoolSubjectCatalog.splitSubjectAndClass("VE 6A"))
        assertEquals("VE 6A", com.example.domain.IndianSchoolSubjectCatalog.combineSubjectAndClass("VE", "6a"))
        assertEquals("LIBRARY", com.example.domain.IndianSchoolSubjectCatalog.combineSubjectAndClass("LIBRARY", ""))
        assertEquals("", com.example.domain.IndianSchoolSubjectCatalog.combineSubjectAndClass("   ", ""))
    }

    @Test
    fun check52_weekGridTodayOverrideAutoResetAndWeeklyDefaultReset() {
        val monday = LocalDate.of(2026, 12, 7) // Monday
        val tuesday = monday.plusDays(1)       // Tuesday

        val savedTeacherTt = mapOf(
            "1" to listOf("CI 5A", "VE 6A", "ART 2B", "COMPUTER 3A", "", "COMPUTER 4A", "ART 1B", "LIBRARY 5A"),
            "2" to listOf("COMPUTER 3B", "COMPUTER 4B", "LIBRARY 5B", "COMPUTER 5B", "", "ART 2B", "", "VE 6A"),
            "3" to listOf("COMPUTER 3B", "COMPUTER 5A", "", "LIBRARY 3B", "ART 3A", "LIBRARY 5A", "ART 4B", ""),
            "4" to listOf("", "ART 1A", "COMPUTER 5B", "", "LIBRARY 1B", "COMPUTER 4B", "ART 2A", "VE 6B"),
            "5" to listOf("", "LIBRARY 3A", "ART 1A", "", "ART 1B", "COMPUTER 4A", "GAMES 3A", ""),
            "6" to listOf("CLA 3A", "", "LIBRARY 1B", "COMPUTER 3A", "ART 3A", "ART 4A", "", "LIBRARY 1A")
        )
        val permanentModifiedTt = savedTeacherTt + (
            "1" to listOf("PHY 12A", "VE 6A", "ART 2B", "COMPUTER 3A", "", "COMPUTER 4A", "ART 1B", "LIBRARY 5A")
        )

        val stateWithTodayOverride = defaultData.copy(
            tt = permanentModifiedTt,
            baseTt = savedTeacherTt,
            ov = mapOf(ScheduleEngine.isoDate(monday) to mapOf("1" to "SUBSTITUTION 10A")),
            tp = mapOf("CI 5A" to listOf(TopicEntry("07/12", "Scratch loops"))),
            hr = listOf(HolidayRange("2026-12-25", "2026-12-26", "Christmas"))
        )

        // 1. On Monday, Week grid shows Monday's 1-day override in Period II and flags it as today-only
        assertEquals("SUBSTITUTION 10A", ScheduleEngine.weekGridCellText(stateWithTodayOverride, monday, 1, 1))
        assertTrue(ScheduleEngine.isWeekGridCellTodayOverride(stateWithTodayOverride, monday, 1, 1))
        // Non-overridden cells & other days show permanent tt
        assertEquals("PHY 12A", ScheduleEngine.weekGridCellText(stateWithTodayOverride, monday, 1, 0))
        assertFalse(ScheduleEngine.isWeekGridCellTodayOverride(stateWithTodayOverride, monday, 1, 0))
        assertEquals("COMPUTER 3B", ScheduleEngine.weekGridCellText(stateWithTodayOverride, monday, 2, 0))

        // 2. When calendar advances to Tuesday, Monday's row automatically reverts back to permanent tt!
        assertEquals("VE 6A", ScheduleEngine.weekGridCellText(stateWithTodayOverride, tuesday, 1, 1))
        assertFalse(ScheduleEngine.isWeekGridCellTodayOverride(stateWithTodayOverride, tuesday, 1, 1))

        // 3. Weekly Reset brings back saved teacher baseline (baseTt) and clears ov without wiping notes/bells/holidays
        val resetData = com.example.data.TimetableRepository.applyResetWeeklyTimetable(stateWithTodayOverride)
        assertEquals(savedTeacherTt, resetData.tt)
        assertTrue(resetData.ov.isEmpty())
        assertEquals(stateWithTodayOverride.tp, resetData.tp)
        assertEquals(stateWithTodayOverride.bells, resetData.bells)
        assertEquals(stateWithTodayOverride.hr, resetData.hr)
    }

    @Test
    fun check53_labTeacherExcelUpload_parsesAndComparesCleanly() {
        val xlsxBytes = buildMinimalXlsx(
            listOf(
                listOf("Day", "Period 1", "Period 2", "Period 3", "Period 4", "Period 5", "Period 6", "Period 7", "Period 8"),
                listOf("Monday", "COMPUTER 6A", "", "VE 7A", "COMPUTER 8A", "", "BRARY SB", "ART 2A", ""),
                listOf("Tuesday", "", "COMPUTER 7B", "MATHS 6A", "", "COMPUTER 8B", "", "VE 7B", "LIBRARY 4A"),
                listOf("Wednesday", "COMPUTER 6B", "", "ENGLISH 7A", "COMPUTER 8A", "", "", "HINDI 6A", ""),
                listOf("Thursday", "", "VE 6B", "COMPUTER 7A", "", "ART 5A", "COMPUTER 8B", "", ""),
                listOf("Friday", "COMPUTER 6A", "", "", "SCIENCE 7A", "", "COMPUTER 7B", "", "GAMES 6A"),
                listOf("Saturday", "", "COMPUTER 6B", "LIBRARY 4B", "", "", "", "ART 3A", "")
            )
        )

        val imported = SpreadsheetImporter.importFromStream(
            inputStream = java.io.ByteArrayInputStream(xlsxBytes),
            fileName = "Rahul_Sir_Timetable.xlsx"
        )
        assertTrue("Excel import should succeed: ${imported.errorMessage}", imported.success)

        val parsedForLab = com.example.domain.ComputerLabComparator.buildTimetableParseResultFromSpreadsheet(
            result = imported,
            displayName = "Rahul_Sir_Timetable.xlsx"
        )
        assertTrue("Lab parse result should succeed", parsedForLab.success)
        assertEquals("Excel / CSV", parsedForLab.scanEngineLabel)
        assertEquals("Rahul Sir Timetable", parsedForLab.detectedHeaderTitle)
        assertTrue("Should detect classes from Excel", parsedForLab.detectedClassCount >= 20)
        // Normalization cleans OCR/typo cell entries via IndianSchoolSubjectCatalog
        assertEquals("LIBRARY 5B", parsedForLab.grid["1"]?.get(5))
        assertEquals("VE 7A", parsedForLab.grid["1"]?.get(2))
        assertEquals("COMPUTER 6A", parsedForLab.grid["1"]?.get(0))

        // Weekly comparison against default teacher timetable works immediately
        val summary = com.example.domain.ComputerLabComparator.computeWeeklyComparison(
            myTimetable = defaultData.tt,
            otherTimetable = parsedForLab.grid,
            rule = com.example.domain.LabFreeRule.FREE_OR_NON_COMPUTER
        )
        assertTrue("Expected Class 3-5 periods in comparison", summary.totalClass3To5Periods > 0)
        assertTrue("Expected at least one free lab period", summary.freeLabPeriods > 0)
        assertTrue("Expected at least one busy lab period", summary.busyLabPeriods > 0)
    }

    @Test
    fun check54_batteryOptimization_schoolHoursOnlyNotificationAndZeroOvernightWakeups() {
        val zone = java.time.ZoneId.of("UTC")
        // Default bells: Morning assembly 07:30 - 07:50 ... Reading time 13:20 - 13:40 (Mon-Sat)
        val batterySaverData = defaultData.copy(
            ongoing = true,
            ongoingSchoolHoursOnly = true,
            hol = mapOf("2026-12-08" to true) // Mark Tuesday Dec 8 as holiday
        )

        // 1. Before school (Monday 07:15) -> notification MUST NOT show
        val monBefore = LocalDateTime.of(2026, 12, 7, 7, 15, 0)
        assertFalse(NotificationHelper.shouldShowOngoingNotification(batterySaverData, monBefore))

        // 2. Right when school starts (Monday 07:30:00) -> notification MUST appear
        val monStart = LocalDateTime.of(2026, 12, 7, 7, 30, 0)
        assertTrue(NotificationHelper.shouldShowOngoingNotification(batterySaverData, monStart))

        // 3. During class (Monday 08:40) -> notification MUST stay visible
        val monClass = LocalDateTime.of(2026, 12, 7, 8, 40, 0)
        assertTrue(NotificationHelper.shouldShowOngoingNotification(batterySaverData, monClass))

        // 4. One second before school ends (Monday 13:39:59) -> still visible
        val monLastSec = LocalDateTime.of(2026, 12, 7, 13, 39, 59)
        assertTrue(NotificationHelper.shouldShowOngoingNotification(batterySaverData, monLastSec))

        // 5. Exact moment school is over (Monday 13:40:00) and evening (20:00) -> MUST disappear
        val monOver = LocalDateTime.of(2026, 12, 7, 13, 40, 0)
        val monNight = LocalDateTime.of(2026, 12, 7, 20, 0, 0)
        assertFalse(NotificationHelper.shouldShowOngoingNotification(batterySaverData, monOver))
        assertFalse(NotificationHelper.shouldShowOngoingNotification(batterySaverData, monNight))

        // 6. Holiday (Tuesday 09:00) and Sunday (Dec 13 09:00) -> MUST stay hidden
        val tueHoliday = LocalDateTime.of(2026, 12, 8, 9, 0, 0)
        val sundayMorning = LocalDateTime.of(2026, 12, 13, 9, 0, 0)
        assertFalse(NotificationHelper.shouldShowOngoingNotification(batterySaverData, tueHoliday))
        assertFalse(NotificationHelper.shouldShowOngoingNotification(batterySaverData, sundayMorning))

        // 7. When battery-saver school-hours-only is turned OFF, 24/7 mode shows even after school
        val alwaysOnData = batterySaverData.copy(ongoingSchoolHoursOnly = false)
        assertTrue(NotificationHelper.shouldShowOngoingNotification(alwaysOnData, monOver))

        // 8. Zero overnight & holiday wakeups when no widgets are pinned:
        // Monday 13:40 (with Tuesday marked as holiday) jumps straight to Wednesday Dec 9 at 07:30!
        val nextWakeAfterMonOver = com.example.alerts.AlertScheduler.computeNextBoundaryWakeupMillis(
            data = batterySaverData,
            now = monOver,
            hasPinnedWidgets = false,
            zone = zone
        )
        val expectedWedStart = LocalDateTime.of(2026, 12, 9, 7, 30, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedWedStart, nextWakeAfterMonOver)

        // Saturday 13:40 skips Sunday completely and jumps straight to Monday Dec 14 at 07:30!
        val satOver = LocalDateTime.of(2026, 12, 12, 13, 40, 0)
        val nextWakeAfterSatOver = com.example.alerts.AlertScheduler.computeNextBoundaryWakeupMillis(
            data = batterySaverData,
            now = satOver,
            hasPinnedWidgets = false,
            zone = zone
        )
        val expectedNextMonStart = LocalDateTime.of(2026, 12, 14, 7, 30, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedNextMonStart, nextWakeAfterSatOver)

        // When both ongoing notification and widgets are disabled, NO boundary wakeup alarm is scheduled at all
        val noSurfaceWake = com.example.alerts.AlertScheduler.computeNextBoundaryWakeupMillis(
            data = batterySaverData.copy(ongoing = false),
            now = monClass,
            hasPinnedWidgets = false,
            zone = zone
        )
        assertNull(noSurfaceWake)
    }

    @Test
    fun check55_exactSchoolAlarmClockAndAutoTopicCarryForwardNote() {
        val zone = java.time.ZoneId.of("UTC")
        // 1. Exact school-hours AlarmClock priority: during Monday Period II (08:30-09:10) at 08:40
        //    with lead=5, the 09:05 pre-end warning MUST be chosen as the priority AlarmClock trigger
        //    ahead of the 09:10 slot-end boundary.
        val monClass = LocalDateTime.of(2026, 12, 7, 8, 40, 0)
        val alertData = defaultData.copy(
            notif = true,
            lead = 5
        )
        val scheduledEvents = ScheduleEngine.computeScheduledAlerts(
            data = alertData,
            startDate = monClass.toLocalDate(),
            days = 2,
            now = monClass,
            zone = zone
        )
        val priorityAlert = com.example.alerts.AlertScheduler.selectNextPrioritySchoolAlert(
            data = alertData,
            events = scheduledEvents,
            now = monClass,
            zone = zone
        )
        assertNotNull("Expected an imminent priority school alert during class", priorityAlert)
        assertEquals(com.example.domain.AlertKind.PRE_END_WARNING, priorityAlert!!.kind)
        val expectedWarnMs = LocalDateTime.of(2026, 12, 7, 9, 5, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedWarnMs, priorityAlert.triggerAtMillis)

        // Overnight (SchoolOver) and Sunday MUST NOT use AlarmClock
        val monOver = LocalDateTime.of(2026, 12, 7, 13, 40, 0)
        val monNightTrigger = LocalDateTime.of(2026, 12, 7, 14, 0, 0).atZone(zone).toInstant().toEpochMilli()
        assertFalse(
            com.example.alerts.AlertScheduler.shouldUseAlarmClockForTrigger(
                data = alertData,
                now = monOver,
                triggerEpochMillis = monNightTrigger,
                zone = zone
            )
        )
        val sundayNow = LocalDateTime.of(2026, 12, 13, 9, 0, 0)
        val sundayTrigger = LocalDateTime.of(2026, 12, 13, 9, 10, 0).atZone(zone).toInstant().toEpochMilli()
        assertFalse(
            com.example.alerts.AlertScheduler.shouldUseAlarmClockForTrigger(
                data = alertData,
                now = sundayNow,
                triggerEpochMillis = sundayTrigger,
                zone = zone
            )
        )

        // 2. Notification chronometer safety ceiling prevents -0:00, -0:01, -0:02 negative ticking
        val nowMs = 1_700_000_000_000L
        assertEquals(300_000L, NotificationHelper.computeChronometerTimeoutMillis(nowMs + 300_000L, nowMs))
        assertNull(NotificationHelper.computeChronometerTimeoutMillis(nowMs, nowMs))
        assertNull(NotificationHelper.computeChronometerTimeoutMillis(nowMs - 5_000L, nowMs))
        assertNull(NotificationHelper.computeChronometerTimeoutMillis(null, nowMs))

        // 3. Auto carry-forward: saving a Topic covered today for "COMPUTER 5A" automatically populates
        //    "Note for this day" on the next day you teach COMPUTER 5A (Wednesday Period II, idx 1)
        val topicEntry = com.example.model.TopicEntry(
            d = "2026-12-07",
            t = "Teach Scratch loops and sprite animation"
        )
        val dataWithTopic = alertData.copy(
            tp = mapOf("COMPUTER 5A" to listOf(topicEntry))
        )
        val wedDate = java.time.LocalDate.of(2026, 12, 9) // Wednesday Period II (index 1) is COMPUTER 5A
        assertEquals("COMPUTER 5A", ScheduleEngine.effectivePeriodText(dataWithTopic, wedDate, 1))

        val carriedNoteInfo = ScheduleEngine.effectivePeriodNoteInfo(dataWithTopic, wedDate, 1)
        assertNotNull("Expected latest topic to auto carry-forward into Note for this day", carriedNoteInfo)
        assertEquals("Teach Scratch loops and sprite animation", carriedNoteInfo!!.text)
        assertTrue(carriedNoteInfo.isFromTopicCarryForward)
        assertEquals("2026-12-07", carriedNoteInfo.sourceDateStamp)
        assertEquals("Teach Scratch loops and sprite animation", ScheduleEngine.periodNote(dataWithTopic, wedDate, 1))

        // Explicit manual one-day note still takes precedence over carried-forward topic
        val wedNoteKey = ScheduleEngine.periodNoteKey(wedDate, 1)
        val dataWithManualOverride = dataWithTopic.copy(
            pn = mapOf(wedNoteKey to "Collect practical notebooks first")
        )
        val manualInfo = ScheduleEngine.effectivePeriodNoteInfo(dataWithManualOverride, wedDate, 1)
        assertNotNull(manualInfo)
        assertEquals("Collect practical notebooks first", manualInfo!!.text)
        assertFalse(manualInfo.isFromTopicCarryForward)

        // Notification inbox lines must NOT duplicate Note: and Last topic: when carried forward
        val wedDuringClass = LocalDateTime.of(2026, 12, 9, 8, 40, 0)
        val ongoingContent = NotificationHelper.buildOngoingNotificationContent(dataWithTopic, wedDuringClass)
        val topicMatches = ongoingContent.inboxLines.count { it.contains("Teach Scratch loops and sprite animation") }
        assertEquals("Carried-forward topic should appear once without duplication", 1, topicMatches)

        // 4. 4x2 Home-Screen Widget Free Lab & carried-forward Note compact line
        val dataWithFreeLabAndTopic = dataWithTopic.copy(
            labFreeEnabled = true,
            labTeacherName = "Rahul Sir",
            labTeacherTt = mapOf(
                "3" to listOf("", "", "MATHS 7A", "", "", "", "", "") // Wed Period II (idx 1) is blank -> Lab FREE
            )
        )
        val wedLive = ScheduleEngine.evaluateLiveState(dataWithFreeLabAndTopic, wedDuringClass, zone)
        val widgetLine = com.example.widget.PeriodWidgetUpdater.buildMediumLabAndNoteLine(
            data = dataWithFreeLabAndTopic,
            live = wedLive
        )
        assertNotNull("Expected 4x2 home widget to show Free Lab and carried-forward Note", widgetLine)
        assertTrue(widgetLine!!.isLabFreeHighlight)
        assertTrue(widgetLine.text.contains("Lab FREE"))
        assertTrue(widgetLine.text.contains("Teach Scratch loops and sprite animation"))
    }

    private fun buildMinimalXlsx(rows: List<List<String>>): ByteArray {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rIdx, row ->
            sb.append("""<row r="${rIdx + 1}">""")
            row.forEachIndexed { cIdx, value ->
                val colLetter = ('A' + cIdx)
                val ref = "$colLetter${rIdx + 1}"
                val asDouble = value.toDoubleOrNull()
                if (asDouble != null) {
                    sb.append("""<c r="$ref"><v>$value</v></c>""")
                } else {
                    val esc = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    sb.append("""<c r="$ref" t="inlineStr"><is><t>$esc</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sb.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
