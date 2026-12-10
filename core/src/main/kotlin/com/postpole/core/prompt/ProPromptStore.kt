package com.postpole.core.prompt

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/**
 * Persists the non-session fields of [ProPromptState] in Preferences DataStore.
 * Session fields (and the coordinator's save stamp) are never written, so process death clears them.
 * Wrong-typed or malformed stored values are ignored rather than crashing.
 */
class DataStoreProPromptStateStore(
    private val dataStore: DataStore<Preferences>,
    triggerIds: Collection<String>,
) : ProPromptStateStore {
    private val known = triggerIds.toSet()

    override suspend fun load(): ProPromptState {
        val p = dataStore.data.first()
        return ProPromptState(
            sessionCount = p.intOrNull(SESSION_COUNT)?.coerceAtLeast(0) ?: 0,
            installedAt = p.longOrNull(INSTALLED_AT) ?: 0L,
            lastSheetShownAt = p.longOrNull(LAST_SHEET_SHOWN_AT),
            lastCardShownAt = p.longOrNull(LAST_CARD_SHOWN_AT),
            sheetDismissals = p.intOrNull(SHEET_DISMISSALS)?.coerceAtLeast(0) ?: 0,
            cardDismissals = decodeMap(p.stringOrNull(CARD_DISMISSALS), known).mapValues { it.value.toInt() },
            cardLastDismissedAt = decodeMap(p.stringOrNull(CARD_LAST_DISMISSED_AT), known),
            lastHardGateAt = p.longOrNull(LAST_HARD_GATE_AT),
            pending = decodePending(p.stringOrNull(PENDING), known),
        )
    }

    override suspend fun save(state: ProPromptState) {
        dataStore.edit { p ->
            p[SESSION_COUNT] = state.sessionCount
            p[INSTALLED_AT] = state.installedAt
            p.putOrRemove(LAST_SHEET_SHOWN_AT, state.lastSheetShownAt)
            p.putOrRemove(LAST_CARD_SHOWN_AT, state.lastCardShownAt)
            p[SHEET_DISMISSALS] = state.sheetDismissals
            p[CARD_DISMISSALS] = encodeMap(state.cardDismissals.mapValues { it.value.toLong() })
            p[CARD_LAST_DISMISSED_AT] = encodeMap(state.cardLastDismissedAt)
            p.putOrRemove(LAST_HARD_GATE_AT, state.lastHardGateAt)
            p[PENDING] = encodePending(state.pending.values)
        }
    }

    companion object {
        val SESSION_COUNT = intPreferencesKey("pro_prompt_session_count")
        val INSTALLED_AT = longPreferencesKey("pro_prompt_installed_at")
        val LAST_SHEET_SHOWN_AT = longPreferencesKey("pro_prompt_last_sheet_shown_at")
        val LAST_CARD_SHOWN_AT = longPreferencesKey("pro_prompt_last_card_shown_at")
        val SHEET_DISMISSALS = intPreferencesKey("pro_prompt_sheet_dismissals")
        val CARD_DISMISSALS = stringPreferencesKey("pro_prompt_card_dismissals")
        val CARD_LAST_DISMISSED_AT = stringPreferencesKey("pro_prompt_card_last_dismissed_at")
        val LAST_HARD_GATE_AT = longPreferencesKey("pro_prompt_last_hard_gate_at")
        val PENDING = stringPreferencesKey("pro_prompt_pending")

        /** `id=value,id=value`. Ids never contain `,` or `=`. */
        fun encodeMap(map: Map<String, Long>): String = map.entries.joinToString(",") { "${it.key}=${it.value}" }

        /** Skips unknown triggers and malformed entries. */
        fun decodeMap(raw: String?, known: Set<String>): Map<String, Long> {
            if (raw.isNullOrBlank()) return emptyMap()
            val out = LinkedHashMap<String, Long>()
            for (entry in raw.split(',')) {
                val parts = entry.split('=')
                if (parts.size != 2) continue
                val value = parts[1].toLongOrNull() ?: continue
                if (parts[0] in known) out[parts[0]] = value
            }
            return out
        }

        /** `id:qualifiedAt:asCard(0|1)` joined by `,`. */
        fun encodePending(pending: Collection<PendingProPrompt>): String =
            pending.joinToString(",") { "${it.trigger}:${it.qualifiedAt}:${if (it.asCard) 1 else 0}" }

        fun decodePending(raw: String?, known: Set<String>): Map<String, PendingProPrompt> {
            if (raw.isNullOrBlank()) return emptyMap()
            val out = LinkedHashMap<String, PendingProPrompt>()
            for (entry in raw.split(',')) {
                val parts = entry.split(':')
                if (parts.size != 3) continue
                val at = parts[1].toLongOrNull() ?: continue
                if (parts[0] !in known || parts[2] !in setOf("0", "1")) continue
                out[parts[0]] = PendingProPrompt(parts[0], at, parts[2] == "1")
            }
            return out
        }
    }
}

// A key stored with another type reads as "absent" instead of throwing ClassCastException.
private fun Preferences.intOrNull(key: Preferences.Key<Int>): Int? = runCatching { this[key] }.getOrNull()
private fun Preferences.longOrNull(key: Preferences.Key<Long>): Long? = runCatching { this[key] }.getOrNull()
private fun Preferences.stringOrNull(key: Preferences.Key<String>): String? = runCatching { this[key] }.getOrNull()

private fun androidx.datastore.preferences.core.MutablePreferences.putOrRemove(
    key: Preferences.Key<Long>,
    value: Long?,
) {
    if (value == null) remove(key) else this[key] = value
}
