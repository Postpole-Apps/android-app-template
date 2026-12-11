package com.postpole.core.prompt

import com.postpole.core.prompt.ProPromptOutcome.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProPromptPolicyTest {

    private class Harness(
        session: Int,
        installAgeMs: Long = 30 * DAY_MS,
        app: ProPromptAppConfig = testApp(),
        initial: ProPromptState = ProPromptState(),
        var blocks: Boolean = false,
    ) {
        val clock = FakeClock()
        val store = InMemoryProPromptStateStore(
            initial.copy(sessionCount = session - 1, installedAt = clock.now - installAgeMs),
        )
        val policy = ProPromptPolicy(clock, store, app) { blocks }

        suspend fun start() = apply { policy.startSession() }

        /** Backgrounds for [gapMs] (at least the session gap) and returns: a new session. */
        suspend fun newSession(gapMs: Long = SESSION_GAP_MS) {
            policy.onBackgrounded()
            clock.advance(gapMs)
            assertTrue(policy.onForegrounded())
        }

        suspend fun eval(
            t: ProPromptTriggerDef,
            access: ProAccess = ProAccess.FREE,
            slot: Boolean = true,
            config: ProPromptRuntimeConfig = CONFIG,
        ) = policy.evaluate(t, config, access, slot)

        suspend fun qualifyAndEval(t: ProPromptTriggerDef, access: ProAccess = ProAccess.FREE, slot: Boolean = true): ProPromptDecision {
            policy.qualify(t)
            return eval(t, access, slot)
        }

        suspend fun show(t: ProPromptTriggerDef, surface: ProPromptSurface) {
            val d = qualifyAndEval(t)
            assertEquals(SHOW, d.outcome)
            assertEquals(surface, d.surface)
            policy.onShown(t, surface)
        }
    }

    private val sheet = TestTrigger.ENTRIES
    private val sheet2 = TestTrigger.SERVICE
    private val card = TestTrigger.ITEMS

    @Test fun coldStart_neverShows() = runTest {
        val h = Harness(session = 1, installAgeMs = 0).start()
        assertEquals(FIRST_SESSION, h.qualifyAndEval(card).outcome)
        assertEquals(FIRST_SESSION, h.qualifyAndEval(sheet).outcome)
    }

    @Test fun card_session2_restPoint_shows() = runTest {
        val h = Harness(session = 2, installAgeMs = 0).start()
        val d = h.qualifyAndEval(card)
        assertEquals(SHOW, d.outcome)
        assertEquals(ProPromptSurface.CARD, d.surface)
    }

    @Test fun sheet_needsMinSessionAndInstallAge() = runTest {
        val s2 = Harness(session = 2).start()
        assertEquals(MIN_SESSION, s2.qualifyAndEval(sheet).outcome)

        val young = Harness(session = 3, installAgeMs = 2 * DAY_MS - HOUR_MS - MINUTE_MS).start() // 1d 22h 59m
        assertEquals(TOO_SOON_AFTER_INSTALL, young.qualifyAndEval(sheet).outcome)
        val oneDay23h = Harness(session = 3, installAgeMs = DAY_MS + 23 * HOUR_MS).start()
        assertEquals(TOO_SOON_AFTER_INSTALL, oneDay23h.qualifyAndEval(sheet).outcome)
        val exact = Harness(session = 3, installAgeMs = 2 * DAY_MS).start()
        assertEquals(ProPromptDecision(SHOW, ProPromptSurface.SHEET), exact.qualifyAndEval(sheet))
    }

    @Test fun remoteMinSession_raisesSheetSession_butCannotLowerIt() = runTest {
        val h4 = Harness(session = 4).start()
        val strict = ProPromptRuntimeConfig(minSession = 5)
        h4.policy.qualify(sheet)
        assertEquals(MIN_SESSION, h4.eval(sheet, config = strict).outcome)
        val h5 = Harness(session = 5).start()
        h5.policy.qualify(sheet)
        assertEquals(SHOW, h5.eval(sheet, config = strict).outcome)
        // min_session = 1 is raised to 2, and sheets still need session 3.
        val h2 = Harness(session = 2).start()
        h2.policy.qualify(sheet)
        assertEquals(MIN_SESSION, h2.eval(sheet, config = ProPromptRuntimeConfig(minSession = 1)).outcome)
    }

    @Test fun threshold_nMinus1_n_nPlus1() = runTest {
        val h = Harness(session = 2).start()
        val threshold = TEST_THRESHOLD.default
        suspend fun onSave(count: Int): ProPromptOutcome {
            if (count >= CONFIG.coerced(listOf(TEST_THRESHOLD)).thresholds.getValue(TEST_THRESHOLD.rcKey)) h.policy.qualify(card)
            return h.eval(card).outcome
        }
        assertEquals(NOT_PENDING, onSave(threshold - 1))
        assertEquals(SHOW, onSave(threshold))
        assertEquals(SHOW, onSave(threshold + 1))
        assertEquals(1, h.policy.current.pending.size)
    }

    @Test fun zeroItems_nothingQualifies() = runTest {
        val h = Harness(session = 2).start()
        assertEquals(NOT_PENDING, h.eval(card).outcome)
    }

    @Test fun runtimeConfig_clampsEveryThreshold() {
        val c = ProPromptRuntimeConfig(thresholds = mapOf(TEST_THRESHOLD.rcKey to 1)).coerced(listOf(TEST_THRESHOLD))
        assertEquals(5, c.thresholds.getValue(TEST_THRESHOLD.rcKey))
        val hi = ProPromptRuntimeConfig(thresholds = mapOf(TEST_THRESHOLD.rcKey to 99)).coerced(listOf(TEST_THRESHOLD))
        assertEquals(25, hi.thresholds.getValue(TEST_THRESHOLD.rcKey))
        val missing = ProPromptRuntimeConfig().coerced(listOf(TEST_THRESHOLD))
        assertEquals(10, missing.thresholds.getValue(TEST_THRESHOLD.rcKey))
        assertEquals(2, ProPromptRuntimeConfig(minSession = 1).coerced().minSession)
    }

    @Test fun sheetInterval_sevenDays() = runTest {
        val h = Harness(session = 3).start()
        h.show(sheet, ProPromptSurface.SHEET)
        h.newSession(7 * DAY_MS - 1) // day 6.99
        assertEquals(SOFT_WINDOW, h.qualifyAndEval(sheet).outcome)
        h.clock.advance(1) // day 7
        assertEquals(SHOW, h.eval(sheet).outcome)
    }

    @Test fun cardInterval_threeDays_and_fourteenDayReshow() = runTest {
        val h = Harness(session = 2).start()
        h.show(card, ProPromptSurface.CARD)
        h.newSession(3 * DAY_MS - 1)
        assertEquals(CARD_INTERVAL, h.qualifyAndEval(card).outcome)
        h.clock.advance(1)
        assertEquals(SHOW, h.eval(card).outcome)
        h.policy.onShown(card, ProPromptSurface.CARD)
        h.policy.onDismissed(card, ProPromptSurface.CARD)

        h.newSession(14 * DAY_MS - 1) // 14 days minus 1 ms after the dismissal
        assertEquals(CARD_COOLDOWN, h.qualifyAndEval(card).outcome)
        h.clock.advance(1)
        assertEquals(SHOW, h.eval(card).outcome)
    }

    @Test fun cardDifferentTriggerWaitsOnlyForCardInterval_notForReshowCooldown() = runTest {
        val app = ProPromptAppConfig(listOf(card, OtherCard))
        val h = Harness(session = 2, app = app).start()
        h.show(card, ProPromptSurface.CARD)
        h.policy.onDismissed(card, ProPromptSurface.CARD)
        h.newSession(3 * DAY_MS)
        assertEquals(CARD_COOLDOWN, h.qualifyAndEval(card).outcome)
        assertEquals(SHOW, h.qualifyAndEval(OtherCard).outcome)
    }

    private object OtherCard : ProPromptTriggerDef {
        override val id = "other_card"
        override val defaultSurface = ProPromptSurface.CARD
    }

    @Test fun sheetDismissals_threeInTotal_stopSheets() = runTest {
        val h = Harness(session = 3).start()
        val order = listOf(sheet, sheet2, sheet)
        order.forEachIndexed { i, t ->
            if (i > 0) h.newSession(8 * DAY_MS)
            h.show(t, ProPromptSurface.SHEET)
            h.policy.onDismissed(t, ProPromptSurface.SHEET)
        }
        assertEquals(3, h.policy.current.sheetDismissals)
        h.newSession(8 * DAY_MS)
        assertEquals(SHEET_DISMISS_LIMIT, h.qualifyAndEval(sheet2).outcome)
        assertEquals(SHEET_DISMISS_LIMIT, h.qualifyAndEval(sheet).outcome)
    }

    @Test fun twoSheetDismissals_stillAllowed() = runTest {
        val h = Harness(session = 3, initial = ProPromptState(sheetDismissals = 2)).start()
        assertEquals(SHOW, h.qualifyAndEval(sheet).outcome)
    }

    @Test fun card_fourthAfterThreeDismissals_blocked() = runTest {
        val two = Harness(session = 2, initial = ProPromptState(cardDismissals = mapOf(card.id to 2))).start()
        assertEquals(SHOW, two.qualifyAndEval(card).outcome)
        val three = Harness(session = 2, initial = ProPromptState(cardDismissals = mapOf(card.id to 3))).start()
        assertEquals(CARD_DISMISS_LIMIT, three.qualifyAndEval(card).outcome)
    }

    @Test fun removeAds_sheetConvertsToCard_sameTrigger() = runTest {
        val h = Harness(session = 3).start()
        val d = h.qualifyAndEval(sheet, ProAccess.REMOVE_ADS)
        assertEquals(ProPromptDecision(SHOW, ProPromptSurface.CARD), d)
        h.policy.onShown(sheet, ProPromptSurface.CARD)
        h.policy.onDismissed(sheet, ProPromptSurface.CARD)
        assertEquals(0, h.policy.current.sheetDismissals)
        assertEquals(1, h.policy.current.cardDismissals[sheet.id])
        assertEquals(null, h.policy.current.lastSheetShownAt)
    }

    @Test fun removeAds_card_followsCardCaps_notSheetCaps() = runTest {
        // Session 2 would block a sheet, but the converted card only needs session 2.
        val h = Harness(session = 2, installAgeMs = 0).start()
        assertEquals(ProPromptDecision(SHOW, ProPromptSurface.CARD), h.qualifyAndEval(sheet, ProAccess.REMOVE_ADS))
    }

    @Test fun removeAds_noCardSlot_staysPending_thenDropsAfter7Days() = runTest {
        val h = Harness(session = 3).start()
        h.policy.qualify(sheet)
        val qualifiedAt = h.clock.now
        assertEquals(NO_CARD_SLOT, h.eval(sheet, ProAccess.REMOVE_ADS, slot = false).outcome)
        h.clock.advance(7 * DAY_MS) // day 7: still pending
        assertEquals(NO_CARD_SLOT, h.eval(sheet, ProAccess.REMOVE_ADS, slot = false).outcome)
        assertEquals(qualifiedAt, h.policy.current.pending.getValue(sheet.id).qualifiedAt)
        h.clock.advance(1) // day 7 + 1 ms: dropped
        assertEquals(EXPIRED, h.eval(sheet, ProAccess.REMOVE_ADS, slot = false).outcome)
        assertTrue(h.policy.current.pending.isEmpty())
        assertEquals(NOT_PENDING, h.eval(sheet, ProAccess.REMOVE_ADS).outcome)
    }

    @Test fun removeAds_pendingConvertedCardShowsOnceASlotExists() = runTest {
        val h = Harness(session = 3).start()
        h.policy.qualify(sheet)
        assertEquals(NO_CARD_SLOT, h.eval(sheet, ProAccess.REMOVE_ADS, slot = false).outcome)
        assertEquals(ProPromptDecision(SHOW, ProPromptSurface.CARD), h.eval(sheet, ProAccess.REMOVE_ADS, slot = true))
    }

    @Test fun removeAdsPolicyNone_neverShows() = runTest {
        val h = Harness(session = 5, app = testApp(removeAds = RemoveAdsPolicy.NONE)).start()
        assertEquals(REMOVE_ADS_OFF, h.qualifyAndEval(sheet, ProAccess.REMOVE_ADS).outcome)
        assertEquals(REMOVE_ADS_OFF, h.qualifyAndEval(card, ProAccess.REMOVE_ADS).outcome)
        assertEquals(SHOW, h.eval(card, ProAccess.FREE).outcome)
    }

    @Test fun pro_neverShows() = runTest {
        val h = Harness(session = 9).start()
        assertEquals(PRO_OWNER, h.qualifyAndEval(sheet, ProAccess.PRO_OWNER).outcome)
        assertEquals(PRO_OWNER, h.qualifyAndEval(card, ProAccess.PRO_OWNER).outcome)
    }

    @Test fun killSwitch_off_neverShows() = runTest {
        val h = Harness(session = 9).start()
        h.policy.qualify(card)
        assertEquals(DISABLED, h.eval(card, config = ProPromptRuntimeConfig(enabled = false)).outcome)
        assertEquals(SHOW, h.eval(card).outcome)
    }

    @Test fun hardGate_48h_quiet() = runTest {
        val h = Harness(session = 2).start()
        h.policy.onHardGateShown()
        h.clock.advance(47 * HOUR_MS + 59 * MINUTE_MS)
        assertEquals(HARD_GATE, h.qualifyAndEval(card).outcome)
        h.clock.advance(MINUTE_MS)
        assertEquals(SHOW, h.eval(card).outcome)
    }

    @Test fun interstitialSession_blocks() = runTest {
        val h = Harness(session = 3).start()
        h.policy.qualify(card)
        h.policy.onInterstitialShown()
        assertEquals(INTERSTITIAL_SESSION, h.eval(card).outcome)
        h.newSession()
        assertEquals(SHOW, h.eval(card).outcome)
    }

    @Test fun onlyOnePromptPerSession_andShownFlagSet() = runTest {
        val h = Harness(session = 3).start()
        assertFalse(h.policy.current.proPromptShownThisSession)
        h.show(card, ProPromptSurface.CARD)
        assertTrue(h.policy.current.proPromptShownThisSession)
        assertEquals(SESSION_CAP, h.qualifyAndEval(sheet).outcome)
        h.newSession()
        assertFalse(h.policy.current.proPromptShownThisSession)
    }

    @Test fun quietSession_sheetBecomesCardNextSession() = runTest {
        val h = Harness(session = 3).start()
        h.policy.qualify(sheet)
        h.policy.onSaved(earnsQuietSession = true)
        assertEquals(QUIET_SESSION, h.eval(sheet).outcome)
        h.newSession()
        assertEquals(ProPromptDecision(SHOW, ProPromptSurface.CARD), h.eval(sheet))
    }

    @Test fun quietSession_saveBeforeQualify_alsoBecomesCard() = runTest {
        val h = Harness(session = 3).start()
        h.policy.onSaved(earnsQuietSession = true)
        h.policy.qualify(sheet)
        assertEquals(QUIET_SESSION, h.eval(sheet).outcome)
        h.newSession()
        assertEquals(ProPromptSurface.CARD, h.eval(sheet).surface)
    }

    @Test fun normalSave_doesNotBlock() = runTest {
        val h = Harness(session = 3).start()
        h.policy.onSaved(earnsQuietSession = false)
        assertEquals(SHOW, h.qualifyAndEval(sheet).outcome)
    }

    @Test fun guard_blocks_keepsPending() = runTest {
        val h = Harness(session = 2, blocks = true).start()
        assertEquals(GUARD, h.qualifyAndEval(card).outcome)
        assertTrue(card.id in h.policy.current.pending)
        h.blocks = false
        assertEquals(SHOW, h.eval(card).outcome)
    }

    @Test fun capsCoerced_belowFloorRaised() = runTest {
        val low = ProPromptCaps(
            minInstallAgeMs = DAY_MS,
            sheetIntervalMs = DAY_MS,
            cardIntervalMs = DAY_MS,
            cardReshowAfterDismissMs = DAY_MS,
        ).coerced()
        assertEquals(ProPromptCaps(), low)
        assertEquals(3 * DAY_MS, ProPromptCaps(cardIntervalMs = DAY_MS).coerced().cardIntervalMs)
        // Stricter values are kept (Wheelfile passes 3 days of install age and 7 days between cards).
        val strict = ProPromptCaps(minInstallAgeMs = 3 * DAY_MS, cardIntervalMs = 7 * DAY_MS)
        assertEquals(strict, strict.coerced())

        // The policy coerces too: a 1-day card interval behaves as 3 days.
        val h = Harness(session = 2, app = testApp(caps = ProPromptCaps(cardIntervalMs = DAY_MS))).start()
        h.show(card, ProPromptSurface.CARD)
        h.newSession(2 * DAY_MS)
        assertEquals(CARD_INTERVAL, h.qualifyAndEval(card).outcome)
    }

    @Test fun strictCaps_areHonoured() = runTest {
        val h = Harness(session = 3, installAgeMs = 2 * DAY_MS, app = testApp(caps = ProPromptCaps(minInstallAgeMs = 3 * DAY_MS))).start()
        assertEquals(TOO_SOON_AFTER_INSTALL, h.qualifyAndEval(sheet).outcome)
    }

    @Test fun pending_oneEntryPerTrigger_keepsOriginalQualifiedAt() = runTest {
        val h = Harness(session = 2).start()
        h.policy.qualify(card)
        val first = h.clock.now
        h.clock.advance(DAY_MS)
        h.policy.qualify(card)
        assertEquals(1, h.policy.current.pending.size)
        assertEquals(first, h.policy.current.pending.getValue(card.id).qualifiedAt)
    }

    @Test fun clockMovingBackwards_countsAsTooSoon() = runTest {
        val h = Harness(session = 2).start()
        h.show(card, ProPromptSurface.CARD)
        h.newSession()
        h.clock.advance(-DAY_MS)
        assertEquals(CARD_INTERVAL, h.qualifyAndEval(card).outcome)
        h.policy.onHardGateShown()
        h.clock.advance(-HOUR_MS)
        assertEquals(HARD_GATE, h.eval(card).outcome)
    }

    @Test fun sessionGap_2959SameSession_3000NewSession() = runTest {
        val h = Harness(session = 1).start()
        assertEquals(1, h.policy.current.sessionCount)
        h.policy.onBackgrounded()
        h.clock.advance(SESSION_GAP_MS - 1_000) // 29:59
        assertFalse(h.policy.onForegrounded())
        assertEquals(1, h.policy.current.sessionCount)
        h.policy.onBackgrounded()
        h.clock.advance(SESSION_GAP_MS) // 30:00
        assertTrue(h.policy.onForegrounded())
        assertEquals(2, h.policy.current.sessionCount)
    }

    @Test fun foregroundWithoutBackground_isNotANewSession() = runTest {
        val h = Harness(session = 1).start()
        assertFalse(h.policy.onForegrounded())
    }

    @Test fun startSession_incrementsPersistedCount_andKeepsInstallTime() = runTest {
        val h = Harness(session = 4, installAgeMs = 5 * DAY_MS).start()
        assertEquals(4, h.policy.current.sessionCount)
        assertEquals(4, h.store.load().sessionCount)
        assertEquals(h.clock.now - 5 * DAY_MS, h.policy.current.installedAt)
    }

    @Test fun startSession_freshInstall_stampsInstallTime() = runTest {
        val clock = FakeClock()
        val policy = ProPromptPolicy(clock, InMemoryProPromptStateStore(), testApp())
        policy.startSession()
        assertEquals(1, policy.current.sessionCount)
        assertEquals(clock.now, policy.current.installedAt)
    }

    @Test fun sessionFlags_arePerSession_notPersisted() = runTest {
        val h = Harness(session = 3).start()
        h.policy.onInterstitialShown()
        h.policy.onSaved(true)
        val saved = h.store.load()
        h.policy.startSession()
        assertFalse(h.policy.current.interstitialShownThisSession)
        assertFalse(h.policy.current.quietSession)
        assertFalse(saved.quietSession)
        assertFalse(saved.interstitialShownThisSession)
    }

    @Test fun concurrentOnInterstitialAndQualify_noLostFlag() = runBlocking {
        repeat(1_000) { i ->
            val clock = FakeClock()
            val policy = ProPromptPolicy(
                clock,
                InMemoryProPromptStateStore(ProPromptState(sessionCount = 2, installedAt = 1)),
                testApp(),
            )
            policy.startSession()
            val a = CoroutineScope(Dispatchers.Default).async { policy.onInterstitialShown() }
            val b = CoroutineScope(Dispatchers.IO).async { policy.qualify(card) }
            val c = CoroutineScope(Dispatchers.Default).async { policy.onHardGateShown() }
            awaitAll(a, b, c)
            val s = policy.current
            assertTrue("interstitial flag lost at iteration $i", s.interstitialShownThisSession)
            assertTrue("pending lost at iteration $i", card.id in s.pending)
            assertTrue("hard gate lost at iteration $i", s.lastHardGateAt != null)
        }
    }
}
