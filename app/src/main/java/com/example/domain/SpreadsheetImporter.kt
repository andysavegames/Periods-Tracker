package com.example.domain

import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import com.example.model.SlotType
import org.w3c.dom.Element
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

data class SpreadsheetImportResult(
    val success: Boolean,
    val timetable: Map<String, List<String>>? = null,
    val bells: List<BellSlot>? = null,
    val teacherName: String? = null,
    val daysLoaded: Int = 0,
    val slotsLoaded: Int = 0,
    val errorMessage: String? = null
) {
    fun summaryMessage(): String {
        if (!success) return errorMessage ?: "Could not parse file."
        val parts = mutableListOf<String>()
        if (daysLoaded > 0) parts.add("$daysLoaded timetable days")
        if (slotsLoaded > 0) parts.add("$slotsLoaded bell slots")
        if (!teacherName.isNullOrBlank()) parts.add("teacher: $teacherName")
        return if (parts.isEmpty()) {
            "No timetable or bell data detected."
        } else {
            "Imported ${parts.joinToString(", ")}."
        }
    }
}

/**
 * Lightweight native Kotlin parser for modern .xlsx (OOXML ZIP + XML) and .csv files.
 * Zero external Excel dependencies, zero storage permissions required (uses SAF InputStream).
 */
object SpreadsheetImporter {

    private val PERIOD_ROMAN_MAP = mapOf(
        "I" to 0, "1" to 0,
        "II" to 1, "2" to 1,
        "III" to 2, "3" to 2,
        "IV" to 3, "4" to 3,
        "V" to 4, "5" to 4,
        "VI" to 5, "6" to 5,
        "VII" to 6, "7" to 6,
        "VIII" to 7, "8" to 7
    )

    private val TIME_REGEX = Regex("""\b(\d{1,2})\s*[:.]\s*(\d{2})(?:\s*[:.]\s*\d{2})?\s*([AaPp]\.?[Mm]\.?)?\b""")

    fun importFromStream(inputStream: InputStream, fileName: String?): SpreadsheetImportResult {
        val bytes = try {
            inputStream.readBytes()
        } catch (e: Exception) {
            return SpreadsheetImportResult(false, errorMessage = "Unable to read file: ${e.message}")
        }
        if (bytes.isEmpty()) {
            return SpreadsheetImportResult(false, errorMessage = "The selected file is empty.")
        }

        val lowerName = fileName?.lowercase(Locale.ROOT).orEmpty()
        val isZipSignature = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

        if (lowerName.endsWith(".xls") && !isZipSignature) {
            return SpreadsheetImportResult(
                false,
                errorMessage = "Legacy .xls files are not supported. Please save as .xlsx or .csv and import again."
            )
        }

        val sheets: List<List<List<String>>> = try {
            if (isZipSignature || lowerName.endsWith(".xlsx")) {
                parseXlsxSheets(bytes)
            } else {
                listOf(parseCsvRows(bytes))
            }
        } catch (e: Exception) {
            return SpreadsheetImportResult(false, errorMessage = "Failed to read spreadsheet: ${e.message}")
        }

        return extractFromSheets(sheets)
    }

    internal fun extractFromSheets(sheets: List<List<List<String>>>): SpreadsheetImportResult {
        var foundTimetable: MutableMap<String, List<String>>? = null
        var foundBells: List<BellSlot>? = null
        var foundTeacher: String? = null

        for (sheet in sheets) {
            if (foundTeacher == null) {
                foundTeacher = detectTeacherName(sheet)
            }
            if (foundTimetable == null) {
                val tt = detectTimetable(sheet)
                if (tt.isNotEmpty()) {
                    foundTimetable = tt.toMutableMap()
                }
            }
            if (foundBells == null) {
                val bells = detectBellTable(sheet)
                if (bells.size >= 4) {
                    foundBells = bells
                }
            }
        }

        val daysLoaded = foundTimetable?.size ?: 0
        val slotsLoaded = foundBells?.size ?: 0

        if (daysLoaded == 0 && slotsLoaded == 0 && foundTeacher.isNullOrBlank()) {
            return SpreadsheetImportResult(
                success = false,
                errorMessage = "No timetable grid, bell table (4+ slots), or teacher name found in this file."
            )
        }

        // Fill any missing Mon..Sat keys with blank 8-period lists if a partial timetable was imported
        val normalizedTt = foundTimetable?.let { map ->
            val out = mutableMapOf<String, List<String>>()
            for (d in 1..6) {
                val key = d.toString()
                out[key] = map[key] ?: List(8) { "" }
            }
            out
        }

        return SpreadsheetImportResult(
            success = true,
            timetable = normalizedTt,
            bells = foundBells,
            teacherName = foundTeacher,
            daysLoaded = daysLoaded,
            slotsLoaded = slotsLoaded
        )
    }

    private fun detectTeacherName(rows: List<List<String>>): String? {
        for (row in rows) {
            for (c in row.indices) {
                val cell = row[c].trim()
                if (cell.isEmpty()) continue
                val lower = cell.lowercase(Locale.ROOT)
                if (!lower.startsWith("teacher")) continue
                if (lower.contains("arrival")) continue

                val colonIdx = cell.indexOf(':')
                if (colonIdx != -1) {
                    val afterColon = cell.substring(colonIdx + 1).trim()
                    if (afterColon.isNotEmpty()) return afterColon
                }
                // Check next non-empty cell on the same row
                for (next in (c + 1) until row.size) {
                    val candidate = row[next].trim()
                    if (candidate.isNotEmpty()) return candidate
                }
            }
        }
        return null
    }

    private fun parsePeriodHeaderIndex(cell: String): Int? {
        val cleaned = cell.trim()
            .uppercase(Locale.ROOT)
            .removePrefix("PERIOD")
            .removePrefix("PER.")
            .removePrefix("P.")
            .trim()
            .trimEnd('.', ':', '-')
        return PERIOD_ROMAN_MAP[cleaned]
    }

    private fun weekdayKeyFromCell(cell: String): String? {
        val lower = cell.trim().lowercase(Locale.ROOT)
        return when {
            lower.startsWith("mon") -> "1"
            lower.startsWith("tue") -> "2"
            lower.startsWith("wed") -> "3"
            lower.startsWith("thu") -> "4"
            lower.startsWith("fri") -> "5"
            lower.startsWith("sat") -> "6"
            else -> null
        }
    }

    private fun detectTimetable(rows: List<List<String>>): Map<String, List<String>> {
        for (r in rows.indices) {
            val row = rows[r]
            val periodColToIndex = mutableMapOf<Int, Int>()
            for (c in row.indices) {
                val pIdx = parsePeriodHeaderIndex(row[c])
                if (pIdx != null && !periodColToIndex.containsValue(pIdx)) {
                    periodColToIndex[c] = pIdx
                }
            }
            if (periodColToIndex.size >= 4) {
                val result = mutableMapOf<String, List<String>>()
                for (subRowIdx in (r + 1) until rows.size) {
                    val subRow = rows[subRowIdx]
                    val firstNonEmptyIdx = subRow.indexOfFirst { it.isNotBlank() }
                    if (firstNonEmptyIdx == -1) continue
                    val wk = weekdayKeyFromCell(subRow[firstNonEmptyIdx])
                        ?: subRow.firstOrNull()?.let { weekdayKeyFromCell(it) }
                        ?: continue

                    val periods = MutableList(8) { "" }
                    for ((colIdx, pIdx) in periodColToIndex) {
                        val rawVal = subRow.getOrNull(colIdx)?.trim().orEmpty()
                        periods[pIdx] = if (rawVal.equals("free", ignoreCase = true) || rawVal == "-" || rawVal == "—") {
                            ""
                        } else {
                            rawVal
                        }
                    }
                    result[wk] = periods
                }
                if (result.isNotEmpty()) return result
            }
        }
        return emptyMap()
    }

    private fun detectBellTable(rows: List<List<String>>): List<BellSlot> {
        val slots = mutableListOf<BellSlot>()
        for (row in rows) {
            val nonEmpty = row.map { it.trim() }.filter { it.isNotEmpty() }
            if (nonEmpty.size < 2) continue

            val firstCell = nonEmpty.first()
            val slotMeta = classifyBellRowLabel(firstCell) ?: continue

            val times = mutableListOf<Int>()
            for (i in 1 until nonEmpty.size) {
                times.addAll(extractMinutesFromCell(nonEmpty[i]))
            }
            if (times.size < 2) {
                // Also check if start-end times were inside the first cell after a separator
                times.addAll(extractMinutesFromCell(firstCell))
            }
            if (times.size >= 2) {
                val start = times[0]
                var end = times[1]
                if (end <= start && end < 12 * 60) {
                    end += 12 * 60
                }
                if (end > start) {
                    slots.add(
                        BellSlot(
                            n = slotMeta.name,
                            t = slotMeta.type,
                            k = slotMeta.periodIndex,
                            s = start,
                            e = end
                        )
                    )
                }
            }
        }
        if (slots.size < 4) return emptyList()
        return slots.sortedBy { it.s }
    }

    private data class BellLabelMeta(val name: String, val type: String, val periodIndex: Int?)

    private fun classifyBellRowLabel(cell: String): BellLabelMeta? {
        val trimmed = cell.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.contains("arrival")) return null

        val pIdx = parsePeriodHeaderIndex(trimmed)
        if (pIdx != null) {
            return BellLabelMeta(
                name = DefaultSeedData.ROMAN_PERIODS[pIdx],
                type = SlotType.PERIOD,
                periodIndex = pIdx
            )
        }
        // Also accept labels like "Period III" or "3rd Period" where Roman/digit appears cleanly
        val periodMatch = Regex("""(?:^|\b)period\s*([ivx]+|[1-8])(?:\b|$)""", RegexOption.IGNORE_CASE)
            .find(trimmed)
        if (periodMatch != null) {
            val token = periodMatch.groupValues[1].uppercase(Locale.ROOT)
            val idx = PERIOD_ROMAN_MAP[token]
            if (idx != null) {
                return BellLabelMeta(
                    name = DefaultSeedData.ROMAN_PERIODS[idx],
                    type = SlotType.PERIOD,
                    periodIndex = idx
                )
            }
        }

        return when {
            lower.contains("assembly") -> BellLabelMeta(trimmed, SlotType.ASSEMBLY, null)
            lower.contains("recess") || lower.contains("lunch") || lower.contains("break") ->
                BellLabelMeta(trimmed, SlotType.RECESS, null)
            lower.contains("reading") -> BellLabelMeta(trimmed, SlotType.READING, null)
            else -> null
        }
    }

    internal fun extractMinutesFromCell(cell: String): List<Int> {
        val trimmed = cell.trim()
        if (trimmed.isEmpty()) return emptyList()

        // First try standard HH:MM [AM/PM] text matches (handles "07:50AM", "7:50 AM", "07:50 - 08:30", "13:20")
        val matches = TIME_REGEX.findAll(trimmed).toList()
        if (matches.isNotEmpty()) {
            return matches.mapNotNull { m ->
                val rawHour = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                val minute = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                if (minute !in 0..59 || rawHour !in 0..23) return@mapNotNull null
                val meridiem = m.groupValues[3].replace(".", "").uppercase(Locale.ROOT)
                val hour24 = when {
                    meridiem == "AM" -> if (rawHour == 12) 0 else rawHour
                    meridiem == "PM" -> if (rawHour < 12) rawHour + 12 else rawHour
                    rawHour in 1..6 -> rawHour + 12 // Rule: no AM/PM and hour < 7 means PM
                    else -> rawHour
                }
                if (hour24 in 0..23) hour24 * 60 + minute else null
            }
        }

        // Next check Excel numeric serial time fraction (e.g., 0.32638889 for 07:50)
        val numeric = trimmed.toDoubleOrNull()
        if (numeric != null && numeric > 0.0 && numeric < 1.0) {
            val totalMinutes = (numeric * 1440.0).roundToInt().coerceIn(0, 1439)
            return listOf(totalMinutes)
        }
        return emptyList()
    }

    internal fun parseCsvRows(bytes: ByteArray): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val reader = BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8))
        var line: String? = reader.readLine()
        while (line != null) {
            rows.add(parseCsvLine(line.removePrefix("\uFEFF")))
            line = reader.readLine()
        }
        return rows
    }

    private fun parseCsvLine(line: String): List<String> {
        val cells = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    cells.add(sb.toString().trim())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
            i++
        }
        cells.add(sb.toString().trim())
        return cells
    }

    internal fun parseXlsxSheets(bytes: ByteArray): List<List<List<String>>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheetPaths = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()

        return sheetPaths.mapNotNull { path ->
            entries[path]?.let { parseWorksheetXml(it, sharedStrings) }
        }
    }

    private fun newSafeDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }.newDocumentBuilder()

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val doc = newSafeDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val siNodes = doc.getElementsByTagName("si")
        for (i in 0 until siNodes.length) {
            val siElem = siNodes.item(i) as? Element ?: continue
            val tNodes = siElem.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent.orEmpty())
            }
            strings.add(sb.toString())
        }
        return strings
    }

    private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val doc = newSafeDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val rowNodes = doc.getElementsByTagName("row")

        for (r in 0 until rowNodes.length) {
            val rowElem = rowNodes.item(r) as? Element ?: continue
            val cellNodes = rowElem.getElementsByTagName("c")
            val currentRow = mutableMapOf<Int, String>()
            var fallbackCol = 0

            for (c in 0 until cellNodes.length) {
                val cellElem = cellNodes.item(c) as? Element ?: continue
                val ref = cellElem.getAttribute("r")
                val colIndex = if (ref.isNotBlank()) columnRefToIndex(ref) else fallbackCol
                fallbackCol = colIndex + 1

                val cellType = cellElem.getAttribute("t")
                val resolved = when (cellType) {
                    "s" -> {
                        val vText = cellElem.getElementsByTagName("v").item(0)?.textContent?.trim().orEmpty()
                        vText.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                    }
                    "inlineStr" -> {
                        val tNodes = cellElem.getElementsByTagName("t")
                        val sb = StringBuilder()
                        for (tIdx in 0 until tNodes.length) {
                            sb.append(tNodes.item(tIdx).textContent.orEmpty())
                        }
                        sb.toString().trim()
                    }
                    else -> {
                        cellElem.getElementsByTagName("v").item(0)?.textContent?.trim().orEmpty()
                    }
                }
                currentRow[colIndex] = resolved
            }

            if (currentRow.isNotEmpty()) {
                val maxCol = currentRow.keys.maxOrNull() ?: 0
                rows.add(MutableList(maxCol + 1) { idx -> currentRow[idx].orEmpty() })
            }
        }
        return rows
    }

    private fun columnRefToIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }
}
