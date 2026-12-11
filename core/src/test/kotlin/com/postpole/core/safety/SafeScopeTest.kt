package com.postpole.core.safety

import com.postpole.core.analytics.CoreAnalytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException

class SafeScopeTest {
    private class FakeAnalytics : CoreAnalytics {
        val nonFatals = mutableListOf<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) = Unit
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }
    }

    @Test
    fun reportsNormalExceptionOnce() {
        val analytics = FakeAnalytics()
        val error = IOException("disk full")
        safeExceptionHandler(analytics).handleException(EmptyCoroutineContext, error)
        assertEquals(1, analytics.nonFatals.size)
        assertSame(error, analytics.nonFatals.single())
    }

    @Test
    fun ignoresCancellationException() {
        val analytics = FakeAnalytics()
        safeExceptionHandler(analytics).handleException(EmptyCoroutineContext, CancellationException("cancelled"))
        assertTrue(analytics.nonFatals.isEmpty())
    }

    @Test
    fun scopeWithHandlerSwallowsFailureAndReportsOnce() = runBlocking {
        val analytics = FakeAnalytics()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + safeExceptionHandler(analytics))
        scope.launch { throw IllegalStateException("boom") }.join()
        assertEquals(1, analytics.nonFatals.size)
    }
}
