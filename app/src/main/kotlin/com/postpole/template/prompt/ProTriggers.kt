package com.postpole.template.prompt

import com.postpole.core.analytics.CoreAnalytics
import com.postpole.core.prompt.ProAccess
import com.postpole.core.prompt.ProPromptTriggerDef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow

/**
 * The one place an app qualifies a Pro prompt trigger. It forwards to `ProPromptPolicy.qualify`, skips when
 * the user already owns Pro, and never throws (a failure is recorded as a non-fatal) so a call inside
 * `viewModelScope.launch` cannot crash the app. Cancellation is always rethrown.
 *
 * [qualifier] is `policy::qualify` in production; it is a function so tests can supply a fake.
 */
class ProTriggers(
    private val qualifier: suspend (ProPromptTriggerDef) -> Unit,
    private val access: StateFlow<ProAccess?>,
    private val analytics: CoreAnalytics,
) {
    suspend fun qualify(trigger: ProPromptTriggerDef) {
        // `null` (entitlement not loaded yet) is treated as not Pro; the policy re-checks at evaluate time.
        if (access.value == ProAccess.PRO_OWNER) return
        try {
            qualifier(trigger)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            analytics.recordNonFatal(e)
        }
    }
}
