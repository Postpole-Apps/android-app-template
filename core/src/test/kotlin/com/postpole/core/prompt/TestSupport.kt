package com.postpole.core.prompt

import com.postpole.core.analytics.CoreAnalytics
import java.util.concurrent.CopyOnWriteArrayList

enum class TestTrigger(override val id: String, override val defaultSurface: ProPromptSurface) : ProPromptTriggerDef {
    ENTRIES("entries_milestone", ProPromptSurface.SHEET),
    SERVICE("service_logged", ProPromptSurface.SHEET),
    ITEMS("items_milestone", ProPromptSurface.CARD),
}

val TEST_THRESHOLD = ProPromptThreshold("t_threshold", default = 10, min = 5, max = 25)

fun testApp(
    removeAds: RemoveAdsPolicy = RemoveAdsPolicy.CARD_ONLY,
    caps: ProPromptCaps = ProPromptCaps(),
) = ProPromptAppConfig(TestTrigger.entries, listOf(TEST_THRESHOLD), removeAds, caps)

class FakeClock(var now: Long = 100 * DAY_MS) : () -> Long {
    override fun invoke() = now
    fun advance(ms: Long) {
        now += ms
    }
}

class RecordingAnalytics : CoreAnalytics {
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    val nonFatals = CopyOnWriteArrayList<Throwable>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events.add(name to params)
    }
    override fun recordNonFatal(throwable: Throwable) {
        nonFatals.add(throwable)
    }
}

val CONFIG = ProPromptRuntimeConfig(enabled = true, minSession = 3)
