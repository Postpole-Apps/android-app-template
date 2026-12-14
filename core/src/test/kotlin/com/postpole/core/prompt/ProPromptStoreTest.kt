package com.postpole.core.prompt

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProPromptStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val ids = TestTrigger.entries.map { it.id }

    private fun <T> withStore(file: File, block: suspend (DataStoreProPromptStateStore, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> T): T = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ds = PreferenceDataStoreFactory.create(scope = scope) { file }
        try {
            block(DataStoreProPromptStateStore(ds, ids), ds)
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    @Test fun roundTrip_allFields() {
        val file = File(tmp.root, "a.preferences_pb")
        val state = ProPromptState(
            sessionCount = 7,
            installedAt = 111L,
            lastSheetShownAt = 222L,
            lastCardShownAt = 333L,
            sheetDismissals = 2,
            cardDismissals = mapOf("items_milestone" to 3),
            cardLastDismissedAt = mapOf("items_milestone" to 444L),
            lastHardGateAt = 555L,
            pending = mapOf(
                "entries_milestone" to PendingProPrompt("entries_milestone", 666L, asCard = true),
                "service_logged" to PendingProPrompt("service_logged", 777L),
            ),
        )
        withStore(file) { store, _ -> store.save(state) }
        // A fresh DataStore on the same file is a process restart.
        val loaded = withStore(file) { store, _ -> store.load() }
        assertEquals(state, loaded)
    }

    @Test fun roundTrip_sessionFieldsAreNotPersisted() {
        val file = File(tmp.root, "b.preferences_pb")
        withStore(file) { store, _ ->
            store.save(ProPromptState(sessionCount = 1, quietSession = true, interstitialShownThisSession = true, proPromptShownThisSession = true))
        }
        val loaded = withStore(file) { store, _ -> store.load() }
        assertEquals(ProPromptState(sessionCount = 1), loaded)
    }

    @Test fun repeatedRestarts_keepAccumulatingState() {
        val file = File(tmp.root, "e.preferences_pb")
        repeat(3) { run ->
            withStore(file) { store, _ ->
                val loaded = store.load()
                assertEquals(run, loaded.sessionCount)
                store.save(loaded.copy(sessionCount = loaded.sessionCount + 1, installedAt = 42L))
            }
        }
        val loaded = withStore(file) { store, _ -> store.load() }
        assertEquals(3, loaded.sessionCount)
        assertEquals(42L, loaded.installedAt)
    }

    @Test fun clearedOptionalFields_stayClearedAfterRestart() {
        val file = File(tmp.root, "f.preferences_pb")
        withStore(file) { store, _ -> store.save(ProPromptState(lastSheetShownAt = 5L, lastHardGateAt = 6L, pending = mapOf("service_logged" to PendingProPrompt("service_logged", 7L)))) }
        withStore(file) { store, _ -> store.save(store.load().copy(lastSheetShownAt = null, lastHardGateAt = null, pending = emptyMap())) }
        assertEquals(ProPromptState(), withStore(file) { store, _ -> store.load() })
    }

    @Test fun emptyStore_loadsDefaults() {
        assertEquals(ProPromptState(), withStore(File(tmp.root, "c.preferences_pb")) { s, _ -> s.load() })
    }

    @Test fun decode_ignoresUnknownTriggerAndMalformedEntries() {
        val known = ids.toSet()
        val map = DataStoreProPromptStateStore.decodeMap(
            "items_milestone=3,gone_trigger=4,entries_milestone=abc,broken,service_logged=1=2,,service_logged=5",
            known,
        )
        assertEquals(mapOf("items_milestone" to 3L, "service_logged" to 5L), map)

        val pending = DataStoreProPromptStateStore.decodePending(
            "items_milestone:10:0,gone:1:0,entries_milestone:x:0,service_logged:5:2,entries_milestone:9:1,bad",
            known,
        )
        assertEquals(mapOf("entries_milestone" to PendingProPrompt("entries_milestone", 9L, true), "items_milestone" to PendingProPrompt("items_milestone", 10L)), pending)
        assertEquals(emptyMap<String, Long>(), DataStoreProPromptStateStore.decodeMap(null, known))
        assertEquals(emptyMap<String, PendingProPrompt>(), DataStoreProPromptStateStore.decodePending("", known))
    }

    @Test fun wrongTypeStoredValues_areIgnored() {
        val file = File(tmp.root, "d.preferences_pb")
        val loaded = withStore(file) { store, ds ->
            ds.edit {
                // Same key names as the real ones, wrong types.
                it[stringPreferencesKey("pro_prompt_session_count")] = "seven"
                it[stringPreferencesKey("pro_prompt_sheet_dismissals")] = "x"
                it[stringPreferencesKey("pro_prompt_installed_at")] = "y"
            }
            store.load()
        }
        assertEquals(ProPromptState(), loaded)
    }

    @Test fun keysUnchanged() {
        val s = DataStoreProPromptStateStore
        assertEquals("pro_prompt_session_count", s.SESSION_COUNT.name)
        assertEquals("pro_prompt_installed_at", s.INSTALLED_AT.name)
        assertEquals("pro_prompt_last_sheet_shown_at", s.LAST_SHEET_SHOWN_AT.name)
        assertEquals("pro_prompt_last_card_shown_at", s.LAST_CARD_SHOWN_AT.name)
        assertEquals("pro_prompt_sheet_dismissals", s.SHEET_DISMISSALS.name)
        assertEquals("pro_prompt_card_dismissals", s.CARD_DISMISSALS.name)
        assertEquals("pro_prompt_card_last_dismissed_at", s.CARD_LAST_DISMISSED_AT.name)
        assertEquals("pro_prompt_last_hard_gate_at", s.LAST_HARD_GATE_AT.name)
        assertEquals("pro_prompt_pending", s.PENDING.name)
    }
}
