package com.postpole.core.review

import android.app.Activity
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import com.postpole.core.analytics.CoreAnalytics
import com.postpole.core.analytics.NoOpCoreAnalytics
import java.util.concurrent.TimeUnit

const val REVIEW_PROMPT_REQUESTED = "review_prompt_requested"
const val REVIEW_TRIGGER = "trigger"

/** A value moment worth asking for a review. [id] is the GA4 `trigger` enum value. */
interface ReviewTriggerDef {
    val id: String
}

/** What the rest of the app knows about the current session. */
interface ReviewSessionInfo {
    /** 1 for the first session after install. */
    val sessionNumber: Int
    val paywallViewedThisSession: Boolean
    val proPromptShownThisSession: Boolean
    val interstitialShownThisSession: Boolean
}

interface ReviewPrompter {
    /** Returns true when the UI should now call [launchInAppReview]. */
    suspend fun requestIfEligible(trigger: ReviewTriggerDef): Boolean
}

/**
 * Rules: once per trigger moment, at most once per 90 days, never in session 1, never in a session with a
 * paywall view, an automatic Pro prompt or an interstitial. No pre-question and no custom UI.
 */
class ReviewPolicy(
    private val dataStore: DataStore<Preferences>,
    private val clock: () -> Long,
    private val sessionInfo: ReviewSessionInfo,
    private val analytics: CoreAnalytics = NoOpCoreAnalytics,
) : ReviewPrompter {

    override suspend fun requestIfEligible(trigger: ReviewTriggerDef): Boolean {
        if (sessionInfo.sessionNumber < 2) return false
        if (sessionInfo.paywallViewedThisSession ||
            sessionInfo.proPromptShownThisSession ||
            sessionInfo.interstitialShownThisSession
        ) {
            return false
        }
        var request = false
        dataStore.edit { prefs ->
            val now = clock()
            val done = prefs[TRIGGERS_DONE].orEmpty()
            val last = prefs[LAST_PROMPT]
            // A clock that moved backwards counts as too soon.
            val tooSoon = last != null && now - last < MIN_INTERVAL_MS
            if (trigger.id !in done && !tooSoon) {
                request = true
                prefs[TRIGGERS_DONE] = done + trigger.id
                prefs[LAST_PROMPT] = now
            }
        }
        if (request) analytics.logEvent(REVIEW_PROMPT_REQUESTED, mapOf(REVIEW_TRIGGER to trigger.id))
        return request
    }

    companion object {
        val MIN_INTERVAL_MS = TimeUnit.DAYS.toMillis(90)

        // Same key the template has always used, so the 90-day clock survives an upgrade.
        internal val LAST_PROMPT = longPreferencesKey("review_last_prompt")
        internal val TRIGGERS_DONE = stringSetPreferencesKey("review_triggers_done")
    }
}

/** Shows the Play In-App Review sheet. Play decides whether it actually appears (quota); failures are ignored. */
suspend fun launchInAppReview(activity: Activity, onError: (Throwable) -> Unit = {}) {
    try {
        val manager = ReviewManagerFactory.create(activity)
        manager.launchReview(activity, manager.requestReview())
    } catch (e: Exception) {
        onError(e)
    }
}
