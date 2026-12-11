package com.postpole.core.safety

import com.postpole.core.analytics.CoreAnalytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class SafeScopeTest {
    private class Recording : CoreAnalytics {
        val errors = mutableListOf<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) = Unit
        override fun recordNonFatal(throwable: Throwable) { errors += throwable }
    }

    @Test
    fun reportsNormalExceptionOnce() = runTest {
        val analytics = Recording()
        val scope = CoroutineScope(
            SupervisorJob() + UnconfinedTestDispatcher(testScheduler) + safeExceptionHandler(analytics),
        )
        val boom = IOException("disk full")
        scope.launch { throw boom }.join()
        assertEquals(listOf<Throwable>(boom), analytics.errors)
    }

    @Test
    fun ignoresCancellationException() {
        val analytics = Recording()
        safeExceptionHandler(analytics).handleException(Job(), CancellationException("cancelled"))
        assertEquals(emptyList<Throwable>(), analytics.errors)
    }
}
