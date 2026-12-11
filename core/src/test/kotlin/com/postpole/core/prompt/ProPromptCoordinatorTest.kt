package com.postpole.core.prompt

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProPromptCoordinatorTest {

    private val home = ProPromptRestPoint("home", hasCardSlot = true, hasSheetHost = false)
    private val card = TestTrigger.ITEMS
    private val sheet = TestTrigger.ENTRIES

    private class Rig(session: Int = 3, blocks: Boolean = false) {
        val clock = FakeClock()
        val analytics = RecordingAnalytics()
        val access = MutableStateFlow<ProAccess?>(ProAccess.FREE)
        var reads = 0
        val policy = ProPromptPolicy(
            clock,
            InMemoryProPromptStateStore(ProPromptState(sessionCount = session - 1, installedAt = clock.now - 30 * DAY_MS)),
            testApp(),
        ) { blocks }
        val source = ProPromptConfigSource { app ->
            reads++
            StaticProPromptConfig.read(app)
        }
        val coordinator = ProPromptCoordinator(policy, source, analytics, access)

        suspend fun start() = apply { policy.startSession() }

        /** Bounded poll, as the analytics fake is written from other threads in app code. */
        suspend fun awaitEvents(n: Int) = withTimeout(10_000) {
            while (analytics.events.size < n) yield()
        }
    }

    @Test fun launch_noSave_returnsNull() = runTest {
        val r = Rig().start()
        r.policy.qualify(card)
        assertNull(r.coordinator.onRestPoint(home))
        assertTrue(r.analytics.events.isEmpty())
    }

    @Test fun plainNavigation_returnsNull() = runTest {
        val r = Rig().start()
        r.policy.qualify(card)
        repeat(3) { assertNull(r.coordinator.onRestPoint(home)) }
        assertTrue(r.analytics.events.isEmpty())
        assertTrue(card.id in r.policy.current.pending)
    }

    @Test fun returnAfterSave_belowThreshold_returnsNull() = runTest {
        val r = Rig().start()
        r.coordinator.markSaveCompleted() // nothing qualified
        assertNull(r.coordinator.onRestPoint(home))
        assertTrue(r.analytics.events.isEmpty())
    }

    @Test fun returnAfterSave_thresholdReached_returnsCard() = runTest {
        val r = Rig().start()
        r.coordinator.markSaveCompleted()
        r.policy.qualify(card)
        val prompt = r.coordinator.onRestPoint(home)
        assertEquals(ActiveProPrompt(card, ProPromptSurface.CARD), prompt)
        assertEquals(prompt, r.coordinator.active.value)
        r.awaitEvents(1)
        assertEquals(listOf(PRO_PROMPT_SHOWN to mapOf("trigger" to "items_milestone", "surface" to "card")), r.analytics.events.toList())
        assertTrue(r.policy.current.proPromptShownThisSession)
        assertTrue(r.policy.current.pending.isEmpty())
    }

    @Test fun sheetWithoutSheetHost_staysPending() = runTest {
        val r = Rig().start()
        r.policy.qualify(sheet)
        r.coordinator.markSaveCompleted()
        assertNull(r.coordinator.onRestPoint(home))
        assertTrue(sheet.id in r.policy.current.pending)
        assertTrue(r.analytics.events.isEmpty())
    }

    @Test fun sheetWithSheetHost_shows() = runTest {
        val r = Rig().start()
        r.policy.qualify(sheet)
        r.coordinator.markSaveCompleted()
        val p = r.coordinator.onRestPoint(home.copy(hasSheetHost = true))
        assertEquals(ProPromptSurface.SHEET, p?.surface)
    }

    @Test fun proOwner_getsNothing() = runTest {
        val r = Rig().start()
        r.access.value = ProAccess.PRO_OWNER
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        assertNull(r.coordinator.onRestPoint(home))
    }

    @Test fun waitsForAccess_nullThenFree_shows() = runTest {
        val r = Rig().start()
        r.access.value = null
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        val result = async { r.coordinator.onRestPoint(home) }
        advanceUntilIdle()
        assertFalse(result.isCompleted)
        assertTrue(r.analytics.events.isEmpty())
        r.access.value = ProAccess.FREE
        assertNotNull(result.await())
        r.awaitEvents(1)
    }

    @Test fun waitsForAccess_nullThenPro_neverShows() = runTest {
        val r = Rig().start()
        r.access.value = null
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        val result = async { r.coordinator.onRestPoint(home) }
        advanceUntilIdle()
        r.access.value = ProAccess.PRO_OWNER
        assertNull(result.await())
        assertTrue(r.analytics.events.isEmpty())
    }

    @Test fun ctaTap_returnsAutoPrefixedTrigger_andLogsCta() = runTest {
        val r = Rig().start()
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        val prompt = r.coordinator.onRestPoint(home)!!
        assertEquals("auto_items_milestone", r.coordinator.onCtaTapped(prompt))
        r.awaitEvents(2)
        assertEquals(PRO_PROMPT_CTA_TAP, r.analytics.events[1].first)
        assertEquals(mapOf("trigger" to "items_milestone", "surface" to "card"), r.analytics.events[1].second)
        assertNull(r.coordinator.active.value)
        assertEquals(0, r.policy.current.cardDismissals.size) // a CTA is not a dismissal
    }

    @Test fun dismissed_logsMethod_recordsDismissal_andClearsActive() = runTest {
        val r = Rig().start()
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        val prompt = r.coordinator.onRestPoint(home)!!
        r.coordinator.onDismissed(prompt, ProPromptDismissMethod.SWIPE)
        r.awaitEvents(2)
        assertEquals(PRO_PROMPT_DISMISSED, r.analytics.events[1].first)
        assertEquals("swipe", r.analytics.events[1].second[METHOD])
        assertEquals(1, r.policy.current.cardDismissals[card.id])
        assertNull(r.coordinator.active.value)
        // A second report for the same prompt is ignored.
        r.coordinator.onDismissed(prompt, ProPromptDismissMethod.CLOSE)
        assertEquals(1, r.policy.current.cardDismissals[card.id])
        assertEquals(2, r.analytics.events.size)
    }

    @Test fun rotation_doesNotRelogShown() = runTest {
        val r = Rig().start()
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        val first = r.coordinator.onRestPoint(home)
        val shownAt = r.policy.current.lastCardShownAt
        // The Activity is recreated and the screen asks again, with or without another save.
        assertEquals(first, r.coordinator.onRestPoint(home))
        r.coordinator.markSaveCompleted()
        assertEquals(first, r.coordinator.onRestPoint(home))
        r.awaitEvents(1)
        assertEquals(1, r.analytics.events.size)
        assertEquals(shownAt, r.policy.current.lastCardShownAt)
        assertEquals(1, r.reads)
    }

    @Test fun saveFlagIsDiscardedWhenANewSessionStartsAfterThirtyMinutes() = runTest {
        val r = Rig().start()
        r.coordinator.markSaveCompleted()
        r.policy.onBackgrounded()
        r.clock.advance(SESSION_GAP_MS)
        assertTrue(r.policy.onForegrounded())
        assertFalse(r.coordinator.consumeSaveCompleted())
    }

    @Test fun saveFlagSurvivesAShortBackgroundInTheSameSession() = runTest {
        val r = Rig().start()
        r.coordinator.markSaveCompleted()
        r.policy.onBackgrounded()
        r.clock.advance(SESSION_GAP_MS - 1)
        assertFalse(r.policy.onForegrounded())
        assertTrue(r.coordinator.consumeSaveCompleted())
        assertFalse(r.coordinator.consumeSaveCompleted()) // still one-shot
    }

    @Test fun saveFlagIsDiscardedByAColdStartSession() = runTest {
        val r = Rig().start()
        r.coordinator.markSaveCompleted()
        r.policy.startSession()
        assertFalse(r.coordinator.consumeSaveCompleted())
    }

    @Test fun saveFlag_neverSetMeansNoEvaluation() = runTest {
        val r = Rig().start()
        assertFalse(r.coordinator.consumeSaveCompleted())
    }

    @Test fun pendingPromptIsNotShownOnTheFirstRestPointOfALaterSession() = runTest {
        val r = Rig(session = 3).start()
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        r.policy.onBackgrounded()
        r.clock.advance(SESSION_GAP_MS)
        assertTrue(r.policy.onForegrounded())

        assertNull(r.coordinator.onRestPoint(home))
        assertTrue(card.id in r.policy.current.pending)
        assertTrue(r.analytics.events.isEmpty())
        assertEquals(0, r.reads)

        // A new save in this session, then a rest point, shows it.
        r.coordinator.markSaveCompleted()
        assertEquals(card, r.coordinator.onRestPoint(home)?.trigger)
    }

    @Test fun twoSavesInOneSessionEvaluateOnce() = runTest {
        val r = Rig(blocks = true).start() // blocked, so nothing shows and evaluations stay countable
        r.policy.qualify(card)
        r.coordinator.markSaveCompleted()
        r.coordinator.markSaveCompleted()
        assertNull(r.coordinator.onRestPoint(home))
        assertNull(r.coordinator.onRestPoint(home))
        assertEquals(1, r.reads)
    }

    @Test fun coldStartAfterProcessDeath_neverShowsFromAStalePendingPrompt() = runTest {
        val first = Rig(session = 3).start()
        first.policy.qualify(card)
        first.coordinator.markSaveCompleted()
        // Process death: a new coordinator over the persisted state; the stamp is gone.
        val second = ProPromptCoordinator(
            ProPromptPolicy(first.clock, InMemoryProPromptStateStore(first.policy.current), testApp()).also { it.startSession() },
            StaticProPromptConfig,
            first.analytics,
            first.access,
        )
        assertNull(second.onRestPoint(home))
    }
}
