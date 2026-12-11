package com.postpole.core.safety

import com.postpole.core.analytics.CoreAnalytics
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlin.coroutines.cancellation.CancellationException

/**
 * Builds a handler for app-level scopes: reports the uncaught exception as one non-fatal
 * and swallows it, so a storage or policy failure never kills the process.
 * [CancellationException] is neither reported nor treated as a failure.
 */
fun safeExceptionHandler(analytics: CoreAnalytics): CoroutineExceptionHandler =
    CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        // Reporting must never crash either.
        runCatching { analytics.recordNonFatal(throwable) }
    }
