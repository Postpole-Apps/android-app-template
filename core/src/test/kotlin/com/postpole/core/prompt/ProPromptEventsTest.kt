package com.postpole.core.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProPromptEventsTest {

    private val triggerIds = TestTrigger.entries.map { it.id }.toSet()
    private val surfaceIds = ProPromptSurface.entries.map { it.id }.toSet()
    private val methodIds = ProPromptDismissMethod.entries.map { it.id }.toSet()

    @Test fun paramsAreEnumsOnly() {
        for (t in TestTrigger.entries) for (s in ProPromptSurface.entries) {
            val base = proPromptParams(t, s)
            assertEquals(setOf("trigger", "surface"), base.keys)
            assertTrue(base["trigger"] in triggerIds)
            assertTrue(base["surface"] in surfaceIds)
            for (m in ProPromptDismissMethod.entries) {
                val withMethod = proPromptParams(t, s, m)
                assertEquals(setOf("trigger", "surface", "method"), withMethod.keys)
                assertTrue(withMethod["method"] in methodIds)
                assertTrue(withMethod.values.all { it is String })
            }
        }
    }

    @Test fun loggedEvents_useOnlyDeclaredParamShapes() {
        val a = RecordingAnalytics()
        val t = TestTrigger.ITEMS
        a.logProPromptShown(t, ProPromptSurface.CARD)
        a.logProPromptDismissed(t, ProPromptSurface.CARD, ProPromptDismissMethod.NOT_NOW)
        a.logProPromptCtaTap(t, ProPromptSurface.CARD)
        assertEquals(listOf("pro_prompt_shown", "pro_prompt_dismissed", "pro_prompt_cta_tap"), a.events.map { it.first })
        assertEquals(setOf("trigger", "surface"), a.events[0].second.keys)
        assertEquals(setOf("trigger", "surface", "method"), a.events[1].second.keys)
        assertEquals(setOf("trigger", "surface"), a.events[2].second.keys)
    }

    @Test fun noCountOrIdInEventNames() {
        val names = listOf(PRO_PROMPT_SHOWN, PRO_PROMPT_DISMISSED, PRO_PROMPT_CTA_TAP)
        names.forEach { assertTrue(it, Regex("^[a-z_]+$").matches(it)) }
        assertEquals(names.size, names.toSet().size)
    }

    @Test fun enumIdsMatchTheDocumentedValues() {
        assertEquals(setOf("sheet", "card"), surfaceIds)
        assertEquals(setOf("close", "not_now", "swipe"), methodIds)
        assertEquals("auto_items_milestone", TestTrigger.ITEMS.proScreenTrigger)
    }
}
