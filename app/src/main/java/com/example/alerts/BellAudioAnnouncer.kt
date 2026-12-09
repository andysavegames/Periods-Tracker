package com.example.alerts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class BellChimeStyle(val id: String, val label: String, val description: String) {
    DEFAULT("default", "System beep", "Standard Android notification tone"),
    SCHOOL_BELL("school_bell", "School bell", "Warm triple classroom bell chime"),
    SOFT_CHIME("soft_chime", "Soft chime", "Gentle two-note descending chime"),
    DOUBLE_TONE("double_tone", "Double tone", "Crisp two-pulse transition bell"),
    CUSTOM("custom", "Phone tone", "Pick any ringtone or notification sound from your phone");

    companion object {
        fun fromId(id: String?): BellChimeStyle =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}

/**
 * On-device classroom bell chime synthesizer (AudioTrack) and spoken bell announcer (TextToSpeech).
 * Zero network permissions required and safe to call from both UI previews and PeriodAlertReceiver.
 */
object BellAudioAnnouncer {

    private val ROMAN_REPLACEMENTS = listOf(
        Regex("\\bPeriod\\s+VIII\\b", RegexOption.IGNORE_CASE) to "Period 8",
        Regex("\\bPeriod\\s+VII\\b", RegexOption.IGNORE_CASE) to "Period 7",
        Regex("\\bPeriod\\s+VI\\b", RegexOption.IGNORE_CASE) to "Period 6",
        Regex("\\bPeriod\\s+IV\\b", RegexOption.IGNORE_CASE) to "Period 4",
        Regex("\\bPeriod\\s+III\\b", RegexOption.IGNORE_CASE) to "Period 3",
        Regex("\\bPeriod\\s+II\\b", RegexOption.IGNORE_CASE) to "Period 2",
        Regex("\\bPeriod\\s+V\\b", RegexOption.IGNORE_CASE) to "Period 5",
        Regex("\\bPeriod\\s+I\\b", RegexOption.IGNORE_CASE) to "Period 1"
    )

    private val SHORT_PERIOD_CODE_REGEX = Regex("\\bP([1-9]|1[0-2])\\b")

    /**
     * Converts a notification title + body into a clear, natural spoken classroom announcement.
     * Pure Kotlin so JVM tests can verify exact spoken scripts.
     */
    fun buildSpokenScript(title: String, body: String): String {
        var cleanTitle = title.trim()
        ROMAN_REPLACEMENTS.forEach { (regex, replacement) ->
            cleanTitle = cleanTitle.replace(regex, replacement)
        }
        cleanTitle = cleanTitle.replace(SHORT_PERIOD_CODE_REGEX, "Period $1")
        cleanTitle = cleanTitle
            .replace("min left", "minutes left", ignoreCase = true)
            .replace(":", ".")
            .replace("•", ",")
            .replace("→", ",")
            .replace(Regex("\\s+"), " ")
            .trim()

        val cleanBody = body.trim()
        // For pre-end warnings, announce where to go next clearly
        if (cleanTitle.contains("minutes left", ignoreCase = true) && cleanBody.isNotBlank()) {
            var nextPart = cleanBody
                .substringBefore("(")
                .replace("GO TO:", "Next class:", ignoreCase = true)
                .replace("|", ".")
                .replace("•", ",")
                .replace("→", ",")
            ROMAN_REPLACEMENTS.forEach { (regex, replacement) ->
                nextPart = nextPart.replace(regex, replacement)
            }
            nextPart = nextPart.replace(SHORT_PERIOD_CODE_REGEX, "Period $1")
            nextPart = nextPart.replace(Regex("\\s+"), " ").trim().trimEnd(',', '.')
            return "$cleanTitle. $nextPart."
        }

        // For slot starts, keep it crisp and immediate (e.g., "Period 4. Computer 3A.")
        return if (cleanTitle.endsWith(".")) cleanTitle else "$cleanTitle."
    }

    /**
     * Plays the selected chime style synchronously on a background thread.
     */
    fun playChime(
        context: Context,
        style: BellChimeStyle,
        customUriString: String
    ) {
        when (style) {
            BellChimeStyle.DEFAULT -> {
                playRingtoneUri(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            }
            BellChimeStyle.CUSTOM -> {
                val uri = customUriString.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                playRingtoneUri(context, uri)
            }
            BellChimeStyle.SCHOOL_BELL -> {
                // Classic harmonic triple classroom bell (E5 -> G#5 -> B5)
                playSynthesizedNotes(
                    listOf(
                        ChimeNote(freqHz = 659.25, durationMs = 240, pauseAfterMs = 70),
                        ChimeNote(freqHz = 830.61, durationMs = 240, pauseAfterMs = 70),
                        ChimeNote(freqHz = 987.77, durationMs = 460, pauseAfterMs = 0)
                    )
                )
            }
            BellChimeStyle.SOFT_CHIME -> {
                // Gentle descending school intercom chime (A5 -> E5)
                playSynthesizedNotes(
                    listOf(
                        ChimeNote(freqHz = 880.0, durationMs = 340, pauseAfterMs = 60),
                        ChimeNote(freqHz = 659.25, durationMs = 560, pauseAfterMs = 0)
                    )
                )
            }
            BellChimeStyle.DOUBLE_TONE -> {
                // Crisp double chime (C6 -> C6)
                playSynthesizedNotes(
                    listOf(
                        ChimeNote(freqHz = 1046.5, durationMs = 190, pauseAfterMs = 110),
                        ChimeNote(freqHz = 1046.5, durationMs = 320, pauseAfterMs = 0)
                    )
                )
            }
        }
    }

    /**
     * Speaks [script] using Android's built-in on-device TextToSpeech and automatically shuts down
     * the TTS engine once speech finishes (or after a safety timeout).
     */
    fun speakAnnouncement(context: Context, script: String) {
        val clean = script.trim()
        if (clean.isEmpty()) return
        val appContext = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            var ttsRef: TextToSpeech? = null
            val cleanup = Runnable {
                runCatching {
                    ttsRef?.stop()
                    ttsRef?.shutdown()
                }
                ttsRef = null
            }
            ttsRef = TextToSpeech(appContext) { status ->
                val engine = ttsRef ?: return@TextToSpeech
                if (status != TextToSpeech.SUCCESS) {
                    cleanup.run()
                    return@TextToSpeech
                }
                runCatching {
                    engine.language = Locale.getDefault()
                    engine.setSpeechRate(0.98f)
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    val utteranceId = "period_timer_tts_${System.currentTimeMillis()}"
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) {
                            mainHandler.removeCallbacks(cleanup)
                            mainHandler.post(cleanup)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            mainHandler.removeCallbacks(cleanup)
                            mainHandler.post(cleanup)
                        }
                    })
                    engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                    // Safety timeout so TTS never lingers if utterance callback fails
                    mainHandler.postDelayed(cleanup, 10_000L)
                }.onFailure {
                    cleanup.run()
                }
            }
        }
    }

    private fun playRingtoneUri(context: Context, uri: Uri) {
        runCatching {
            val ringtone = RingtoneManager.getRingtone(context.applicationContext, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            ringtone.play()
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching {
                    if (ringtone.isPlaying) ringtone.stop()
                }
            }, 3_500L)
        }
    }

    private data class ChimeNote(
        val freqHz: Double,
        val durationMs: Int,
        val pauseAfterMs: Int
    )

    private fun playSynthesizedNotes(notes: List<ChimeNote>) {
        runCatching {
            val sampleRate = 22_050
            val totalSamples = notes.sumOf { ((it.durationMs + it.pauseAfterMs) * sampleRate) / 1000 }
            if (totalSamples <= 0) return

            val pcm = ShortArray(totalSamples)
            var offset = 0
            for (note in notes) {
                val toneSamples = (note.durationMs * sampleRate) / 1000
                val pauseSamples = (note.pauseAfterMs * sampleRate) / 1000
                for (i in 0 until toneSamples) {
                    val t = i.toDouble() / sampleRate.toDouble()
                    val attack = (i / (sampleRate * 0.008)).coerceAtMost(1.0)
                    val decay = exp(-4.8 * t)
                    // Fundamental + bell overtone harmonic for pleasant chime warmth
                    val wave = 0.72 * sin(2.0 * PI * note.freqHz * t) +
                        0.28 * sin(2.0 * PI * note.freqHz * 2.0 * t)
                    val sample = (wave * attack * decay * 0.65 * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    if (offset + i < pcm.size) {
                        pcm[offset + i] = sample.toShort()
                    }
                }
                offset += toneSamples + pauseSamples
            }

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            val totalDurationMs = notes.sumOf { it.durationMs + it.pauseAfterMs }.toLong() + 180L
            Thread.sleep(totalDurationMs)
            track.stop()
            track.release()
        }
    }
}
