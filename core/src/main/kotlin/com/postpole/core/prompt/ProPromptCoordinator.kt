package com.postpole.core.prompt

import com.postpole.core.analytics.CoreAnalytics
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/** A main screen the app declares as a rest point. */
data class ProPromptRestPoint(val id: String, val hasCardSlot: Boolean, val hasSheetHost: Boolean)

/** The prompt currently on screen. Held by the coordinator so rotation never re-logs or re-records it. */
data class ActiveProPrompt(val trigger: ProPromptTriggerDef, val surface: ProPromptSurface)

/**
 * Turns "a save completed" plus "the user is back on a main screen" into at most one prompt.
 * Meant to be a singleton.
 */
class ProPromptCoordinator(
    private val policy: ProPromptPolicy,
    private val configSource: ProPromptConfigSource,
    private val analytics: CoreAnalytics,
    private val access: Flow<ProAccess?>,
) {
    private val saveCompletedInSession = AtomicInteger(NO_SAVE)
    private val _active = MutableStateFlow<ActiveProPrompt?>(null)

    /** What the UI shows. Null when nothing is showing. */
    val active: StateFlow<ActiveProPrompt?> = _active.asStateFlow()

    /**
     * Call first in every "saved" handler. Stamps the session number it was set in, in memory only,
     * so a later session (cold start or a 30+ minute return) discards it and process death clears it.
     */
    fun markSaveCompleted() {
        saveCompletedInSession.set(policy.current.sessionCount)
    }

    /** One-shot: true once after [markSaveCompleted], and only in the same session. */
    fun consumeSaveCompleted(): Boolean {
        val stamp = saveCompletedInSession.getAndSet(NO_SAVE)
        return stamp != NO_SAVE && stamp == policy.current.sessionCount
    }

    /**
     * Call when a main screen is entered or re-entered. Evaluates only when a save completed earlier in
     * this session; returns null at launch, on plain navigation and when nothing is allowed. While a
     * prompt is already showing it returns that prompt without logging again.
     */
    suspend fun onRestPoint(point: ProPromptRestPoint): ActiveProPrompt? {
        if (!consumeSaveCompleted()) return _active.value
        if (_active.value != null) return _active.value
        // A buyer is never treated as free while the entitlement cache is still loading.
        val acc = access.filterNotNull().first()
        val config = configSource.read(policy.app)
        for (trigger in policy.app.triggers) {
            val decision = policy.evaluate(trigger, config, acc, point.hasCardSlot)
            val surface = decision.surface
            if (!decision.show || surface == null) continue
            if (surface == ProPromptSurface.SHEET && !point.hasSheetHost) continue
            val prompt = ActiveProPrompt(trigger, surface)
            // Recording must survive the caller being cancelled by navigation.
            withContext(NonCancellable) {
                policy.onShown(trigger, surface)
                analytics.logProPromptShown(trigger, surface)
                _active.value = prompt
            }
            return prompt
        }
        return null
    }

    suspend fun onDismissed(prompt: ActiveProPrompt, method: ProPromptDismissMethod) {
        withContext(NonCancellable) {
            if (_active.value != prompt) return@withContext
            _active.value = null
            policy.onDismissed(prompt.trigger, prompt.surface)
            analytics.logProPromptDismissed(prompt.trigger, prompt.surface, method)
        }
    }

    /** Logs the tap, hides the prompt (not a dismissal) and returns the Pro screen trigger `auto_<id>`. */
    fun onCtaTapped(prompt: ActiveProPrompt): String {
        analytics.logProPromptCtaTap(prompt.trigger, prompt.surface)
        _active.compareAndSet(prompt, null)
        return prompt.trigger.proScreenTrigger
    }

    private companion object {
        const val NO_SAVE = -1
    }
}
