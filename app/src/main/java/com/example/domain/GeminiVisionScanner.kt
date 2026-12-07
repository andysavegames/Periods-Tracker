package com.example.domain

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.model.BellSlot
import com.example.model.DefaultSeedData
import com.example.model.SlotType
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.Locale

/**
 * Optional cloud AI Vision scanner powered by Firebase AI Logic (Gemini API + App Check).
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic split-timeout failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL) and strict JSON response schemas.
 */
object GeminiVisionScanner {

    private const val TAG = "GeminiVisionScanner"
    private const val PRIMARY_MODEL = "gemini-4-hydrogen"
    private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    private const val PRIMARY_TIMEOUT_MS = 25_000L
    private const val FALLBACK_TIMEOUT_MS = 35_000L

    private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
    private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded"
    )

    private val timetableSchema = Schema.obj(
        properties = mapOf(
            "teacherTitle" to Schema.string(
                description = "Header title above the timetable such as COMPUTER INSTRUCTOR or teacher name, or empty string if absent."
            ),
            "monday" to Schema.array(
                items = Schema.string(),
                description = "Exactly 8 entries for Periods I through VIII on Monday. Empty string for free periods. Never include break columns."
            ),
            "tuesday" to Schema.array(
                items = Schema.string(),
                description = "Exactly 8 entries for Periods I through VIII on Tuesday. Empty string for free periods."
            ),
            "wednesday" to Schema.array(
                items = Schema.string(),
                description = "Exactly 8 entries for Periods I through VIII on Wednesday. Empty string for free periods."
            ),
            "thursday" to Schema.array(
                items = Schema.string(),
                description = "Exactly 8 entries for Periods I through VIII on Thursday. Empty string for free periods."
            ),
            "friday" to Schema.array(
                items = Schema.string(),
                description = "Exactly 8 entries for Periods I through VIII on Friday. Empty string for free periods."
            ),
            "saturday" to Schema.array(
                items = Schema.string(),
                description = "Exactly 8 entries for Periods I through VIII on Saturday. Empty string for free periods."
            ),
            "warnings" to Schema.array(
                items = Schema.string(),
                description = "Short notes about any illegible cells or handwritten edits."
            )
        ),
        optionalProperties = listOf("teacherTitle", "warnings")
    )

    private val bellNoticeSchema = Schema.obj(
        properties = mapOf(
            "suggestedName" to Schema.string(
                description = "Short preset name including effective date or first start time, e.g. '18 Nov (7:30 AM)'."
            ),
            "slots" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(
                            description = "Display name: 'Morning assembly', 'I'..'VIII', 'Recess / Lunch', 'Snack / Food break', or 'Reading time'."
                        ),
                        "category" to Schema.enumeration(
                            values = listOf("assembly", "period", "recess", "snack_break", "reading"),
                            description = "Slot category. Use 'snack_break' for food break, snack, breakfast, short break, or tiffin. NEVER classify breaks as 'period'."
                        ),
                        "periodNumber" to Schema.integer(
                            description = "1 to 8 when category is 'period', otherwise 0."
                        ),
                        "start24h" to Schema.string(
                            description = "Start time in 24-hour HH:MM format (e.g. '07:50', '13:20')."
                        ),
                        "end24h" to Schema.string(
                            description = "End time in 24-hour HH:MM format (e.g. '08:30', '13:40')."
                        )
                    )
                ),
                description = "Chronological list of all bell slots found in the notice."
            ),
            "warnings" to Schema.array(
                items = Schema.string(),
                description = "Any brief caveats about unclear numbers."
            )
        ),
        optionalProperties = listOf("suggestedName", "warnings")
    )

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryTimetableModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, timetableSchema)
    }

    private val fallbackTimetableModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, timetableSchema)
    }

    private val primaryBellModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, bellNoticeSchema)
    }

    private val fallbackBellModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, bellNoticeSchema)
    }

    private fun ensureFirebaseReady(context: Context): String? {
        return runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (FirebaseApp.getApps(context).isEmpty()) {
                "AI Vision needs Firebase google-services.json during the GitHub APK build. Paste app/google-services.json into GitHub Secret GOOGLE_SERVICES_JSON (or use Offline OCR)."
            } else {
                null
            }
        }.getOrElse { err ->
            "Firebase initialization failed: ${err.localizedMessage ?: "missing configuration"}. Use Offline OCR instead."
        }
    }

    private fun formatAiError(e: Exception): String {
        val raw = (e.localizedMessage ?: e.javaClass.simpleName).trim()
        val shortRaw = raw.take(140)
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            "default firebaseapp is not initialized" in lower ->
                "AI Vision needs Firebase google-services.json during the GitHub APK build. Paste app/google-services.json into GitHub Secret GOOGLE_SERVICES_JSON (or use Offline OCR)."
            BuildConfig.DEBUG && ("app check" in lower || "403" in lower || "attestation" in lower || "permission" in lower) ->
                "App Check blocked AI Vision on this v1 Debug test APK ($shortRaw). Use Offline OCR here, test AI Vision in the normal v2 Release APK, or add FIREBASE_APPCHECK_DEBUG_TOKEN in GitHub Secrets."
            else -> "AI Vision scan failed: $shortRaw"
        }
    }

    suspend fun scanTimetableImage(
        context: Context,
        uri: Uri,
        rotationDegrees: Int = 0,
        cropRect: NormalizedCropRect? = null
    ): TimetableGridParseResult {
        ensureFirebaseReady(context)?.let { configError ->
            return TimetableGridParseResult(
                success = false,
                errorMessage = configError,
                scanEngineLabel = "AI Vision"
            )
        }
        val baseBitmap = try {
            BitmapScanUtils.loadUprightBitmap(context, uri, maxEdgePx = 1400)
        } catch (e: Exception) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "Could not open image for AI scan: ${e.message}",
                scanEngineLabel = "AI Vision"
            )
        } ?: return TimetableGridParseResult(
            success = false,
            errorMessage = "Could not decode image for AI scan.",
            scanEngineLabel = "AI Vision"
        )

        val workingBitmap = try {
            BitmapScanUtils.applyRotationAndCrop(baseBitmap, rotationDegrees, cropRect)
        } finally {
            if (rotationDegrees % 360 != 0 || (cropRect != null && !cropRect.isFullImage)) {
                baseBitmap.recycle()
            }
        }

        val prompt = content {
            image(workingBitmap)
            text(
                """
                Read this Indian school weekly teacher timetable grid (MONDAY through SATURDAY, Periods I through VIII).
                The photo may be rotated 90 degrees sideways — read it accurately regardless of orientation.
                CRITICAL RULES:
                1. Output EXACTLY 8 items for each day array (index 0 = Period I, index 1 = Period II, ..., index 7 = Period VIII).
                2. COMPLETELY IGNORE any break columns such as LUNCH, LAUNCH, RECESS, FOOD BREAK, SNACK, BREAKFAST, SHORT BREAK, or TIFFIN — NEVER place a break column into any of the 8 period slots, and NEVER shift Periods V–VIII out of indices 4–7.
                3. Each cell usually has an Indian school (Classes 1–12) subject or short code on line 1 and class/section (1A–12Z) on line 2. Keep printed short codes intact and uppercase (e.g. "VE" = Vocational Education -> "VE 6A", "CI" = Computer -> "CI 5A", "COMPUTER 5A", "ART 2B", "LIBRARY 5B", "CLA 3A", "GAMES 3A", "EVS 4A", "SST 8B", "CS 11A", "IP 12B", "PHY 11A", "CHEM 12A", "BIO 11B", "ACC 12C", "BST 11C", "ECO 12C", "PHE 10A", "WE 7A", "CCA 6B"). Use uppercase single-line format.
                4. If a cell is empty / blank, output "".
                5. If there is a handwritten pen correction over printed text (for example a red 'B' written over 'A' in '3A'), use the handwritten correction (e.g. "LIBRARY 3B").
                6. Ignore bottom signature footers like I/C TIME TABLE, HM, PRINCIPAL.
                """.trimIndent()
            )
        }

        return try {
            val jsonText = runWithFallback(primaryTimetableModel, fallbackTimetableModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return TimetableGridParseResult(
                    success = false,
                    errorMessage = "AI Vision returned an empty response. Please try again or use Offline OCR.",
                    scanEngineLabel = "AI Vision"
                )
            }

            parseTimetableAiJson(jsonText, BitmapScanUtils.normalizeRotationDegrees(rotationDegrees))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Timetable AI Vision timed out", e)
            TimetableGridParseResult(
                success = false,
                errorMessage = "AI Vision scan timed out. Check your internet connection or use Offline OCR.",
                scanEngineLabel = "AI Vision"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Timetable AI Vision failed", e)
            TimetableGridParseResult(
                success = false,
                errorMessage = formatAiError(e),
                scanEngineLabel = "AI Vision"
            )
        } finally {
            workingBitmap.recycle()
        }
    }

    suspend fun scanBellNoticeImage(
        context: Context,
        uri: Uri,
        includeSnackBreak: Boolean = false,
        rotationDegrees: Int = 0,
        cropRect: NormalizedCropRect? = null
    ): BellNoticeParseResult {
        ensureFirebaseReady(context)?.let { configError ->
            return BellNoticeParseResult(
                success = false,
                includeSnackBreak = includeSnackBreak,
                errorMessage = configError,
                scanEngineLabel = "AI Vision"
            )
        }
        val baseBitmap = try {
            BitmapScanUtils.loadUprightBitmap(context, uri, maxEdgePx = 1400)
        } catch (e: Exception) {
            return BellNoticeParseResult(
                success = false,
                includeSnackBreak = includeSnackBreak,
                errorMessage = "Could not open image for AI scan: ${e.message}",
                scanEngineLabel = "AI Vision"
            )
        } ?: return BellNoticeParseResult(
            success = false,
            includeSnackBreak = includeSnackBreak,
            errorMessage = "Could not decode image for AI scan.",
            scanEngineLabel = "AI Vision"
        )

        val workingBitmap = try {
            BitmapScanUtils.applyRotationAndCrop(baseBitmap, rotationDegrees, cropRect)
        } finally {
            if (rotationDegrees % 360 != 0 || (cropRect != null && !cropRect.isFullImage)) {
                baseBitmap.recycle()
            }
        }

        val prompt = content {
            image(workingBitmap)
            text(
                """
                Read this Indian school bell timings notice accurately (even if rotated or photographed at an angle).
                CRITICAL RULES:
                1. Include Morning Assembly (category = 'assembly'), ALL teaching periods I through VIII (category = 'period', periodNumber = 1..8 — make sure Period I is NEVER skipped!), main Recess / Lunch (category = 'recess'), and Reading Time / Zero Period (category = 'reading').
                2. If the notice lists a Food Break, Snack Break, Breakfast Break, Short Break, or Tiffin Break, set category = 'snack_break' and name = 'Snack / Food break' and periodNumber = 0. NEVER classify any break as a teaching period.
                3. Ignore Teacher's Arrival, Student's Arrival, Reporting Time, Gate Close, and Dispersal lines that have only a single timestamp.
                4. Convert all start and end times cleanly to 24-hour HH:MM format (e.g., 01:20 PM -> '13:20', 07:50 AM -> '07:50').
                5. Sort all slots chronologically by start24h.
                """.trimIndent()
            )
        }

        return try {
            val jsonText = runWithFallback(primaryBellModel, fallbackBellModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return BellNoticeParseResult(
                    success = false,
                    includeSnackBreak = includeSnackBreak,
                    errorMessage = "AI Vision returned an empty response. Please try again or use Offline OCR.",
                    scanEngineLabel = "AI Vision"
                )
            }

            parseBellAiJson(
                jsonText = jsonText,
                includeSnackBreak = includeSnackBreak,
                rotationDegrees = BitmapScanUtils.normalizeRotationDegrees(rotationDegrees)
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Bell notice AI Vision timed out", e)
            BellNoticeParseResult(
                success = false,
                includeSnackBreak = includeSnackBreak,
                errorMessage = "AI Vision scan timed out. Check your internet connection or use Offline OCR.",
                scanEngineLabel = "AI Vision"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Bell notice AI Vision failed", e)
            BellNoticeParseResult(
                success = false,
                includeSnackBreak = includeSnackBreak,
                errorMessage = formatAiError(e),
                scanEngineLabel = "AI Vision"
            )
        } finally {
            workingBitmap.recycle()
        }
    }

    private val moshiMapAdapter by lazy {
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        Moshi.Builder().build().adapter<Map<String, Any?>>(mapType)
    }

    internal fun parseTimetableAiJson(
        jsonText: String,
        rotationDegrees: Int = 0
    ): TimetableGridParseResult {
        val obj = moshiMapAdapter.fromJson(jsonText) ?: emptyMap()
        val dayKeys = listOf(
            "1" to "monday",
            "2" to "tuesday",
            "3" to "wednesday",
            "4" to "thursday",
            "5" to "friday",
            "6" to "saturday"
        )

        val grid = linkedMapOf<String, List<String>>()
        val rawLines = mutableListOf<String>()
        var classCount = 0

        for ((dayNum, fieldName) in dayKeys) {
            val arr = obj[fieldName] as? List<*>
            val row = List(8) { idx ->
                val raw = (arr?.getOrNull(idx) as? String).orEmpty().trim()
                    .replace(Regex("\\s+"), " ")
                    .uppercase(Locale.ROOT)
                val cleaned = if (raw in setOf("-", "--", "FREE", "NIL", "NONE", "N/A", "LUNCH", "RECESS", "BREAK", "FOOD BREAK", "SNACK", "SNACK BREAK", "BREAKFAST")) {
                    ""
                } else {
                    IndianSchoolSubjectCatalog.normalizeTimetableCell(raw)
                }
                if (cleaned.isNotEmpty()) classCount++
                cleaned
            }
            grid[dayNum] = row
            rawLines.add("${fieldName.uppercase(Locale.ROOT)}: ${row.joinToString(" | ") { it.ifEmpty { "-" } }}")
        }

        val warnings = mutableListOf<String>()
        (obj["warnings"] as? List<*>)?.forEach { entry ->
            val w = (entry as? String).orEmpty().trim()
            if (w.isNotEmpty()) warnings.add(w)
        }

        val title = (obj["teacherTitle"] as? String).orEmpty().trim().takeIf { it.length in 2..45 }

        if (classCount == 0) {
            return TimetableGridParseResult(
                success = false,
                errorMessage = "AI Vision could not find any classes in this image. Try cropping closer to the grid.",
                rawOcrLines = rawLines,
                scanEngineLabel = "AI Vision",
                appliedRotationDegrees = rotationDegrees
            )
        }

        return TimetableGridParseResult(
            success = true,
            grid = grid,
            detectedClassCount = classCount,
            detectedHeaderTitle = title,
            warnings = warnings,
            rawOcrLines = rawLines,
            scanEngineLabel = "AI Vision",
            appliedRotationDegrees = rotationDegrees
        )
    }

    internal fun parseBellAiJson(
        jsonText: String,
        includeSnackBreak: Boolean,
        rotationDegrees: Int = 0
    ): BellNoticeParseResult {
        val obj = moshiMapAdapter.fromJson(jsonText) ?: emptyMap()
        val slotsArr = obj["slots"] as? List<*>
        val allSlots = mutableListOf<BellSlot>()
        val rawLines = mutableListOf<String>()

        slotsArr?.forEach { rawItem ->
            val item = rawItem as? Map<*, *> ?: return@forEach
            val category = (item["category"] as? String).orEmpty().trim().lowercase(Locale.ROOT)
            val startStr = (item["start24h"] as? String).orEmpty()
            val endStr = (item["end24h"] as? String).orEmpty()
            val startMin = parse24hMinutes(startStr) ?: return@forEach
            val endMin = parse24hMinutes(endStr) ?: return@forEach
            if (endMin <= startMin) return@forEach

            val rawName = (item["name"] as? String).orEmpty().trim()
            val slot = when (category) {
                "period" -> {
                    val pNum = (item["periodNumber"] as? Number)?.toInt() ?: 0
                    if (pNum !in 1..8) return@forEach
                    val k = pNum - 1
                    BellSlot(
                        n = DefaultSeedData.ROMAN_PERIODS[k],
                        t = SlotType.PERIOD,
                        k = k,
                        s = startMin,
                        e = endMin
                    )
                }
                "assembly" -> BellSlot(
                    n = rawName.ifBlank { "Morning assembly" },
                    t = SlotType.ASSEMBLY,
                    k = null,
                    s = startMin,
                    e = endMin
                )
                "reading" -> BellSlot(
                    n = rawName.ifBlank { "Reading time" },
                    t = SlotType.READING,
                    k = null,
                    s = startMin,
                    e = endMin
                )
                "snack_break" -> BellSlot(
                    n = rawName.ifBlank { "Snack / Food break" }.let { label ->
                        if (BellNoticeParser.isSnackOrFoodBreakSlot(BellSlot(label, SlotType.RECESS, null, startMin, endMin))) {
                            label
                        } else {
                            "Snack / Food break"
                        }
                    },
                    t = SlotType.RECESS,
                    k = null,
                    s = startMin,
                    e = endMin
                )
                "recess" -> BellSlot(
                    n = rawName.ifBlank { "Recess / Lunch" },
                    t = SlotType.RECESS,
                    k = null,
                    s = startMin,
                    e = endMin
                )
                else -> return@forEach
            }

            val duplicate = allSlots.any {
                (slot.k != null && it.k == slot.k) ||
                    (slot.k == null && it.t == slot.t && it.s == slot.s)
            }
            if (!duplicate) {
                allSlots.add(slot)
                rawLines.add("${slot.n}: $startStr - $endStr")
            }
        }

        val warnings = mutableListOf<String>()
        (obj["warnings"] as? List<*>)?.forEach { entry ->
            val w = (entry as? String).orEmpty().trim()
            if (w.isNotEmpty()) warnings.add(w)
        }

        val allSorted = allSlots.sortedBy { it.s }
        val hasSnackBreak = allSorted.any { BellNoticeParser.isSnackOrFoodBreakSlot(it) }
        val visibleSlots = BellNoticeParser.filterSlotsForSnackBreak(allSorted, includeSnackBreak)

        if (visibleSlots.size < 4) {
            return BellNoticeParseResult(
                success = false,
                slots = visibleSlots,
                allDetectedSlots = allSorted,
                hasSnackBreakDetected = hasSnackBreak,
                includeSnackBreak = includeSnackBreak,
                errorMessage = "AI Vision found only ${visibleSlots.size} bell slot(s). Try cropping closer to the bell timing table.",
                rawOcrLines = rawLines,
                scanEngineLabel = "AI Vision",
                appliedRotationDegrees = rotationDegrees
            )
        }

        val firstStartLabel = ScheduleEngine.formatMinutesClock(visibleSlots.first().s, use24h = false)
        val suggestedName = (obj["suggestedName"] as? String).orEmpty().trim()
            .ifBlank { "Timings ($firstStartLabel)" }

        return BellNoticeParseResult(
            success = true,
            slots = visibleSlots,
            allDetectedSlots = allSorted,
            hasSnackBreakDetected = hasSnackBreak,
            includeSnackBreak = includeSnackBreak,
            suggestedPresetName = suggestedName,
            warnings = warnings,
            rawOcrLines = rawLines,
            scanEngineLabel = "AI Vision",
            appliedRotationDegrees = rotationDegrees
        )
    }

    private fun parse24hMinutes(raw: String): Int? {
        val clean = raw.trim()
        val parts = clean.split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].take(2).toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }
}
