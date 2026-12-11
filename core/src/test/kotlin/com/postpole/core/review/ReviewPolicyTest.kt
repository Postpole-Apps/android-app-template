package com.postpole.core.review

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.postpole.core.prompt.DAY_MS
import com.postpole.core.prompt.FakeClock
import com.postpole.core.prompt.RecordingAnalytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReviewPolicyTest {
    @get:Rule val tmp = TemporaryFolder()

    private enum class Moment(override val id: String) : ReviewTriggerDef {
        ITEMS_SAVED("items_saved"),
        OTHER("other_moment"),
    }

    private class Session(
        override var sessionNumber: Int = 3,
        override var paywallViewedThisSession: Boolean = false,
        override var proPromptShownThisSession: Boolean = false,
        override var interstitialShownThisSession: Boolean = false,
    ) : ReviewSessionInfo

    private val clock = FakeClock()
    private val session = Session()
    private val analytics = RecordingAnalytics()
    private val scopes = mutableListOf<CoroutineScope>()

    private fun dataStore(name: String = "r.preferences_pb") = CoroutineScope(Dispatchers.IO + SupervisorJob()).let { scope ->
        scopes += scope
        PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, name) }
    }

    private fun policy(ds: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> = dataStore()) =
        ReviewPolicy(ds, clock, session, analytics)

    @After fun tearDown() = runBlocking { scopes.forEach { it.coroutineContext[Job]!!.cancelAndJoin() } }

    @Test fun eligible_requestsOnce() = runBlocking {
        val p = policy()
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
        assertFalse("once per trigger moment", p.requestIfEligible(Moment.ITEMS_SAVED))
    }

    @Test fun firstSession_blocked() = runBlocking {
        session.sessionNumber = 1
        val p = policy()
        assertFalse(p.requestIfEligible(Moment.ITEMS_SAVED))
        session.sessionNumber = 2
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
    }

    @Test fun paywallOrPromptOrInterstitialThisSession_blocked() = runBlocking {
        val p = policy()
        session.paywallViewedThisSession = true
        assertFalse(p.requestIfEligible(Moment.ITEMS_SAVED))
        session.paywallViewedThisSession = false
        session.proPromptShownThisSession = true
        assertFalse(p.requestIfEligible(Moment.ITEMS_SAVED))
        session.proPromptShownThisSession = false
        session.interstitialShownThisSession = true
        assertFalse(p.requestIfEligible(Moment.ITEMS_SAVED))
        session.interstitialShownThisSession = false
        // None of the blocked attempts used up the moment.
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
        assertEquals(1, analytics.events.size)
    }

    @Test fun ninetyDayCap_day89Blocked_day90Allowed() = runBlocking {
        val p = policy()
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
        clock.advance(89 * DAY_MS)
        assertFalse(p.requestIfEligible(Moment.OTHER))
        clock.advance(DAY_MS)
        assertTrue(p.requestIfEligible(Moment.OTHER))
    }

    @Test fun clockMovingBackwards_countsAsTooSoon() = runBlocking {
        val p = policy()
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
        clock.advance(-DAY_MS)
        assertFalse(p.requestIfEligible(Moment.OTHER))
    }

    @Test fun logsReviewPromptRequestedWithTriggerEnum() = runBlocking {
        val p = policy()
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
        assertEquals(listOf("review_prompt_requested" to mapOf("trigger" to "items_saved")), analytics.events.toList())
        // Nothing is logged when no request is made.
        assertFalse(p.requestIfEligible(Moment.ITEMS_SAVED))
        assertEquals(1, analytics.events.size)
    }

    @Test fun existingLastPromptKeyRespected() = runBlocking {
        val ds = dataStore("legacy.preferences_pb")
        // A template that already asked for a review 10 days ago wrote this key.
        ds.edit { it[longPreferencesKey("review_last_prompt")] = clock.now - 10 * DAY_MS }
        val p = policy(ds)
        assertFalse(p.requestIfEligible(Moment.ITEMS_SAVED))
        clock.advance(80 * DAY_MS)
        assertTrue(p.requestIfEligible(Moment.ITEMS_SAVED))
        assertEquals("review_last_prompt", ReviewPolicy.LAST_PROMPT.name)
        assertEquals(clock.now, ds.data.first()[ReviewPolicy.LAST_PROMPT])
    }

    @Test fun stateSurvivesRestart() = runBlocking {
        val first = dataStore("restart.preferences_pb")
        assertTrue(policy(first).requestIfEligible(Moment.ITEMS_SAVED))
        scopes.removeLast().coroutineContext[Job]!!.cancelAndJoin()

        val p2 = policy(dataStore("restart.preferences_pb"))
        assertFalse(p2.requestIfEligible(Moment.ITEMS_SAVED))
        clock.advance(100 * DAY_MS)
        assertFalse("the moment is still used up", p2.requestIfEligible(Moment.ITEMS_SAVED))
        assertTrue(p2.requestIfEligible(Moment.OTHER))
    }
}
