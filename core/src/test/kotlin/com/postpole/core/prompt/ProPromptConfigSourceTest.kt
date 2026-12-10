package com.postpole.core.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProPromptConfigSourceTest {

    private class FakeReader(
        val remote: MutableMap<String, Any> = mutableMapOf(),
        val local: Map<String, Any> = emptyMap(),
    ) : RemoteValueReader {
        override fun isRemote(key: String) = key in remote
        override fun boolean(key: String) = (remote[key] ?: local[key]) as Boolean
        override fun long(key: String) = ((remote[key] ?: local[key]) as Number).toLong()
    }

    private val app = testApp()
    private val key = TEST_THRESHOLD.rcKey

    @Test fun static_returnsDefaults() {
        val c = StaticProPromptConfig.read(app)
        assertTrue(c.enabled)
        assertEquals(3, c.minSession)
        assertEquals(mapOf(key to 10), c.thresholds)
    }

    @Test fun nonRemoteValue_fallsBackToDefault() {
        // Static/default values in Remote Config (not fetched from the server) must be ignored.
        val reader = FakeReader(local = mapOf(RC_AUTO_PROMPT_ENABLED to false, RC_AUTO_PROMPT_MIN_SESSION to 9, key to 20))
        val c = RemoteProPromptConfig(reader).read(app)
        assertTrue(c.enabled)
        assertEquals(3, c.minSession)
        assertEquals(10, c.thresholds.getValue(key))
    }

    @Test fun remoteValues_areUsed() {
        val reader = FakeReader(mutableMapOf(RC_AUTO_PROMPT_ENABLED to false, RC_AUTO_PROMPT_MIN_SESSION to 5, key to 20))
        val c = RemoteProPromptConfig(reader).read(app)
        assertFalse(c.enabled)
        assertEquals(5, c.minSession)
        assertEquals(20, c.thresholds.getValue(key))
    }

    @Test fun clamp_min_max_forEveryThreshold() {
        val other = ProPromptThreshold("other_key", default = 3, min = 2, max = 4)
        val two = ProPromptAppConfig(TestTrigger.entries, listOf(TEST_THRESHOLD, other))
        fun read(a: Int, b: Int, minSession: Int) = RemoteProPromptConfig(
            FakeReader(mutableMapOf(key to a, other.rcKey to b, RC_AUTO_PROMPT_MIN_SESSION to minSession)),
        ).read(two)

        val low = read(-5, 0, 1)
        assertEquals(5, low.thresholds.getValue(key))
        assertEquals(2, low.thresholds.getValue(other.rcKey))
        assertEquals(2, low.minSession) // floor 2

        val high = read(1_000, 99, 10)
        assertEquals(25, high.thresholds.getValue(key))
        assertEquals(4, high.thresholds.getValue(other.rcKey))
        assertEquals(10, high.minSession)

        val edges = read(5, 4, 2)
        assertEquals(5, edges.thresholds.getValue(key))
        assertEquals(4, edges.thresholds.getValue(other.rcKey))
    }

    @Test fun readerFailure_fallsBackToDefaults() {
        val boom = object : RemoteValueReader {
            override fun isRemote(key: String) = true
            override fun boolean(key: String): Boolean = error("boom")
            override fun long(key: String): Long = error("boom")
        }
        val c = RemoteProPromptConfig(boom).read(app)
        assertTrue(c.enabled)
        assertEquals(3, c.minSession)
        assertEquals(10, c.thresholds.getValue(key))
    }
}
