package com.example

import com.example.domain.BellNoticeParser
import com.example.domain.HeroStyle
import com.example.domain.LiveSchedulePhase
import com.example.domain.OcrTextPiece
import com.example.domain.ScheduleEngine
import com.example.domain.SpreadsheetImporter
import com.example.model.AppData
import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import com.example.model.HolidayRange
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.zip.ZipEntry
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
        val p2Warning = alerts.firstOrNull { it.title.contains("Period II") && it.title.contains("5 min left") }
        assertNotNull(p2Warning)
        assertTrue(p2Warning!!.body.contains("GO TO: Period III"))
        assertTrue(p2Warning.body.contains("Class 2B"))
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
