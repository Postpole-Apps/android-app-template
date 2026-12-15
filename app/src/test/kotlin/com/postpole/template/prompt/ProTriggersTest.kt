package com.postpole.template.prompt

import com.postpole.core.analytics.CoreAnalytics
import com.postpole.core.prompt.ProAccess
import com.postpole.core.prompt.ProPromptTriggerDef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProTriggersTest {

    private class Analytics : CoreAnalytics {
        val nonFatals = mutableListOf<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) = Unit
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }
    }

    private class Rig(access: ProAccess?, val failure: Throwable? = null) {
        val calls = mutableListOf<ProPromptTriggerDef>()
        val analytics = Analytics()
        val triggers = ProTriggers(
            qualifier = {
                calls += it
                failure?.let { f -> throw f }
            },
            access = MutableStateFlow(access),
            analytics = analytics,
        )
    }

    @Test
    fun proOwner_isSkipped() = runTest {
        val r = Rig(ProAccess.PRO_OWNER)
        r.triggers.qualify(TemplateProTrigger.ITEMS_MILESTONE)
        assertTrue(r.calls.isEmpty())
    }

    @Test
    fun nonProUser_forwardsOnce() = runTest {
        for (access in listOf(ProAccess.FREE, ProAccess.REMOVE_ADS, null)) {
            val r = Rig(access)
            r.triggers.qualify(TemplateProTrigger.ITEMS_MILESTONE)
            assertEquals(listOf<ProPromptTriggerDef>(TemplateProTrigger.ITEMS_MILESTONE), r.calls)
            assertTrue(r.analytics.nonFatals.isEmpty())
        }
    }

    @Test
    fun throwingPolicy_doesNotCrashAndRecordsOneNonFatal() = runTest {
        val boom = IllegalStateException("boom")
        val r = Rig(ProAccess.FREE, failure = boom)
        r.triggers.qualify(TemplateProTrigger.ITEMS_MILESTONE)
        assertEquals(1, r.analytics.nonFatals.size)
        assertSame(boom, r.analytics.nonFatals.single())
    }

    @Test
    fun cancellation_isRethrownAndNotRecorded() = runTest {
        val r = Rig(ProAccess.FREE, failure = CancellationException("cancelled"))
        try {
            r.triggers.qualify(TemplateProTrigger.ITEMS_MILESTONE)
            fail("expected CancellationException")
        } catch (e: CancellationException) {
            assertEquals("cancelled", e.message)
        }
        assertTrue(r.analytics.nonFatals.isEmpty())
    }
}
