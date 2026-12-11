package com.postpole.core.analytics

/**
 * Analytics seam for `:core`, so the module needs no Firebase Analytics import.
 * The app's `Analytics` extends it. Values may be String, Long, Int, Double or Boolean.
 */
interface CoreAnalytics {
    fun logEvent(name: String, params: Map<String, Any> = emptyMap())

    /** Records a handled exception (Crashlytics non-fatal). */
    fun recordNonFatal(throwable: Throwable)
}

/** Does nothing. For apps and tests without analytics. */
object NoOpCoreAnalytics : CoreAnalytics {
    override fun logEvent(name: String, params: Map<String, Any>) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}
