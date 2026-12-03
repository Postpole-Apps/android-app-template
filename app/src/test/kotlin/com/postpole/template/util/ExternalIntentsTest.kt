package com.postpole.template.util

import android.content.ActivityNotFoundException
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalIntentsTest {
    @Test
    fun `activity not found returns failure without throwing`() {
        val result = ExternalIntents.launch { throw ActivityNotFoundException("none") }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ActivityNotFoundException)
    }

    @Test
    fun `security exception returns failure without throwing`() {
        val result = ExternalIntents.launch { throw SecurityException("blocked") }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
    }

    @Test
    fun `successful launch returns success`() {
        var launched = false
        val result = ExternalIntents.launch { launched = true }
        assertTrue(result.isSuccess)
        assertTrue(launched)
    }
}
