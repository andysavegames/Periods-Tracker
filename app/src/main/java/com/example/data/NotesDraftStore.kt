package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Context.notesDraftDataStore: DataStore<Preferences> by preferencesDataStore(name = "period_timer_drafts_prefs")

data class AddNoteDraft(
    val scopeKey: String = "", // "" for general "+ Add note", or canonical classKey for "+ Log"
    val classKey: String = "",
    val topicText: String = "",
    val savedAtMillis: Long = 0L
) {
    fun hasContent(): Boolean = topicText.isNotBlank()
}

data class EditNoteDraft(
    val classKey: String = "",
    val topicIndex: Int = -1,
    val dateLabel: String = "",
    val topicText: String = "",
    val savedAtMillis: Long = 0L
) {
    fun hasContent(): Boolean = classKey.isNotBlank() && topicIndex >= 0 && topicText.isNotBlank()
}

data class PeriodSheetDraft(
    val dateIso: String = "",
    val periodIndex: Int = -1,
    val noteText: String = "",
    val topicText: String = "",
    val savedAtMillis: Long = 0L
) {
    fun hasContent(): Boolean = noteText.isNotBlank() || topicText.isNotBlank()
}

sealed interface RecoverableNotesDraft {
    val savedAtMillis: Long
    val previewText: String
    val classLabel: String

    data class Add(val draft: AddNoteDraft) : RecoverableNotesDraft {
        override val savedAtMillis: Long get() = draft.savedAtMillis
        override val previewText: String get() = draft.topicText.trim()
        override val classLabel: String get() = draft.classKey.ifBlank { "New note" }
    }

    data class Edit(val draft: EditNoteDraft) : RecoverableNotesDraft {
        override val savedAtMillis: Long get() = draft.savedAtMillis
        override val previewText: String get() = draft.topicText.trim()
        override val classLabel: String get() = "${draft.classKey} (${draft.dateLabel})"
    }
}

data class NotesDraftStoreState(
    val addDraftsByScope: Map<String, AddNoteDraft> = emptyMap(),
    val editDraft: EditNoteDraft? = null,
    val periodDrafts: Map<String, PeriodSheetDraft> = emptyMap()
) {
    fun getAddDraft(preselectedClassKey: String?): AddNoteDraft? {
        val scopeKey = normalizeScopeKey(preselectedClassKey)
        return addDraftsByScope[scopeKey]?.takeIf { it.hasContent() }
    }

    fun getEditDraft(classKey: String, index: Int): EditNoteDraft? {
        val draft = editDraft ?: return null
        return draft.takeIf {
            it.hasContent() &&
                it.classKey.equals(classKey, ignoreCase = true) &&
                it.topicIndex == index
        }
    }

    fun getPeriodDraft(dateIso: String, periodIndex: Int): PeriodSheetDraft? {
        return periodDrafts[periodDraftKey(dateIso, periodIndex)]?.takeIf { it.hasContent() }
    }

    fun mostRecentNotesTabDraft(): RecoverableNotesDraft? {
        val candidates = mutableListOf<RecoverableNotesDraft>()
        addDraftsByScope.values
            .filter { it.hasContent() }
            .forEach { candidates.add(RecoverableNotesDraft.Add(it)) }
        editDraft?.takeIf { it.hasContent() }?.let {
            candidates.add(RecoverableNotesDraft.Edit(it))
        }
        return candidates.maxByOrNull { it.savedAtMillis }
    }

    companion object {
        fun normalizeScopeKey(preselectedClassKey: String?): String =
            preselectedClassKey?.trim()?.uppercase().orEmpty()

        fun periodDraftKey(dateIso: String, periodIndex: Int): String = "$dateIso-$periodIndex"
    }
}

/**
 * Persists auto-saved editor drafts in a dedicated local DataStore file,
 * completely isolated from the main schedule/notes document so periodic draft flushes
 * never trigger alarm rescheduling or pollute JSON/ZIP backups.
 */
class NotesDraftStore(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(NotesDraftStoreState::class.java)

    val draftStateFlow: Flow<NotesDraftStoreState> = context.notesDraftDataStore.data.map { prefs ->
        val raw = prefs[KEY_DRAFTS_JSON]
        if (raw.isNullOrBlank()) {
            NotesDraftStoreState()
        } else {
            runCatching { adapter.fromJson(raw) }.getOrNull() ?: NotesDraftStoreState()
        }
    }

    private suspend fun updateDrafts(transform: (NotesDraftStoreState) -> NotesDraftStoreState) {
        context.notesDraftDataStore.edit { prefs ->
            val current = prefs[KEY_DRAFTS_JSON]
                ?.let { runCatching { adapter.fromJson(it) }.getOrNull() }
                ?: NotesDraftStoreState()
            val updated = transform(current)
            prefs[KEY_DRAFTS_JSON] = adapter.toJson(updated)
        }
    }

    suspend fun saveAddDraft(
        preselectedClassKey: String?,
        classKey: String,
        topicText: String,
        savedAtMillis: Long = System.currentTimeMillis()
    ) = updateDrafts { current ->
        applySaveAddDraft(current, preselectedClassKey, classKey, topicText, savedAtMillis)
    }

    suspend fun clearAddDraft(preselectedClassKey: String?) = updateDrafts { current ->
        applyClearAddDraft(current, preselectedClassKey)
    }

    suspend fun saveEditDraft(
        classKey: String,
        topicIndex: Int,
        dateLabel: String,
        topicText: String,
        savedAtMillis: Long = System.currentTimeMillis()
    ) = updateDrafts { current ->
        applySaveEditDraft(current, classKey, topicIndex, dateLabel, topicText, savedAtMillis)
    }

    suspend fun clearEditDraft() = updateDrafts { current ->
        current.copy(editDraft = null)
    }

    suspend fun savePeriodDraft(
        dateIso: String,
        periodIndex: Int,
        noteText: String,
        topicText: String,
        savedAtMillis: Long = System.currentTimeMillis()
    ) = updateDrafts { current ->
        applySavePeriodDraft(current, dateIso, periodIndex, noteText, topicText, savedAtMillis)
    }

    suspend fun clearPeriodDraft(dateIso: String, periodIndex: Int) = updateDrafts { current ->
        applyClearPeriodDraft(current, dateIso, periodIndex)
    }

    companion object {
        private val KEY_DRAFTS_JSON = stringPreferencesKey("period_timer_notes_drafts_v1")

        const val AUTO_SAVE_DEBOUNCE_MS = 800L
        const val AUTO_SAVE_PERIODIC_MS = 3_000L

        private val CLOCK_12H = DateTimeFormatter.ofPattern("h:mm:ss a", Locale.getDefault())
        private val CLOCK_24H = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault())

        fun formatDraftTimestamp(savedAtMillis: Long, use24h: Boolean): String {
            if (savedAtMillis <= 0L) return ""
            val time = Instant.ofEpochMilli(savedAtMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalTime()
            return time.format(if (use24h) CLOCK_24H else CLOCK_12H)
        }

        fun applySaveAddDraft(
            current: NotesDraftStoreState,
            preselectedClassKey: String?,
            classKey: String,
            topicText: String,
            savedAtMillis: Long
        ): NotesDraftStoreState {
            val scopeKey = NotesDraftStoreState.normalizeScopeKey(preselectedClassKey)
            if (topicText.isBlank()) {
                return current.copy(addDraftsByScope = current.addDraftsByScope - scopeKey)
            }
            val draft = AddNoteDraft(
                scopeKey = scopeKey,
                classKey = classKey.trim(),
                topicText = topicText,
                savedAtMillis = savedAtMillis
            )
            return current.copy(addDraftsByScope = current.addDraftsByScope + (scopeKey to draft))
        }

        fun applyClearAddDraft(
            current: NotesDraftStoreState,
            preselectedClassKey: String?
        ): NotesDraftStoreState {
            val scopeKey = NotesDraftStoreState.normalizeScopeKey(preselectedClassKey)
            return current.copy(addDraftsByScope = current.addDraftsByScope - scopeKey)
        }

        fun applySaveEditDraft(
            current: NotesDraftStoreState,
            classKey: String,
            topicIndex: Int,
            dateLabel: String,
            topicText: String,
            savedAtMillis: Long
        ): NotesDraftStoreState {
            if (topicText.isBlank() || classKey.isBlank() || topicIndex < 0) {
                return current.copy(editDraft = null)
            }
            return current.copy(
                editDraft = EditNoteDraft(
                    classKey = classKey.trim(),
                    topicIndex = topicIndex,
                    dateLabel = dateLabel,
                    topicText = topicText,
                    savedAtMillis = savedAtMillis
                )
            )
        }

        fun applySavePeriodDraft(
            current: NotesDraftStoreState,
            dateIso: String,
            periodIndex: Int,
            noteText: String,
            topicText: String,
            savedAtMillis: Long
        ): NotesDraftStoreState {
            val key = NotesDraftStoreState.periodDraftKey(dateIso, periodIndex)
            if (noteText.isBlank() && topicText.isBlank()) {
                return current.copy(periodDrafts = current.periodDrafts - key)
            }
            val draft = PeriodSheetDraft(
                dateIso = dateIso,
                periodIndex = periodIndex,
                noteText = noteText,
                topicText = topicText,
                savedAtMillis = savedAtMillis
            )
            // Cap to latest 15 period drafts so storage stays tiny
            val nextMap = (current.periodDrafts + (key to draft))
                .entries
                .sortedByDescending { it.value.savedAtMillis }
                .take(15)
                .associate { it.key to it.value }
            return current.copy(periodDrafts = nextMap)
        }

        fun applyClearPeriodDraft(
            current: NotesDraftStoreState,
            dateIso: String,
            periodIndex: Int
        ): NotesDraftStoreState {
            val key = NotesDraftStoreState.periodDraftKey(dateIso, periodIndex)
            return current.copy(periodDrafts = current.periodDrafts - key)
        }
    }
}
