package com.postpole.core.safety

import com.postpole.core.analytics.CoreAnalytics
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlin.coroutines.cancellation.CancellationException

/**
 * A [CoroutineExceptionHandler] for app-level scopes: reports the failure once as a non-fatal and swallows it,
 * so a DataStore or policy failure never kills the process. [CancellationException] is never reported.
 */
fun safeExceptionHandler(analytics: CoreAnalytics): CoroutineExceptionHandler =
    CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        // Reporting must not itself crash the app.
        runCatching { analytics.recordNonFatal(throwable) }
    }
