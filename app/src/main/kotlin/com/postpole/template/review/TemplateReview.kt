package com.postpole.template.review

import com.postpole.core.prompt.ProPromptPolicy
import com.postpole.core.review.ReviewSessionInfo
import com.postpole.core.review.ReviewTriggerDef
import java.util.concurrent.atomic.AtomicInteger

/** The template's review moments. Apps list their own value moments here. */
enum class TemplateReviewTrigger(override val id: String) : ReviewTriggerDef {
    ITEMS_SAVED("items_saved"),
}

/** Remembers the session in which the Pro screen (the paywall) was viewed. In memory only. */
class PaywallTracker {
    private val viewedInSession = AtomicInteger(NONE)

    fun markViewed(sessionNumber: Int) = viewedInSession.set(sessionNumber)

    fun viewedIn(sessionNumber: Int) = viewedInSession.get() == sessionNumber

    private companion object {
        const val NONE = -1
    }
}

/** Reads the prompt policy's session state, so the review rules share its session definition. */
class TemplateSessionInfo(
    private val policy: ProPromptPolicy,
    private val paywall: PaywallTracker,
) : ReviewSessionInfo {
    override val sessionNumber: Int get() = policy.current.sessionCount
    override val paywallViewedThisSession: Boolean get() = paywall.viewedIn(policy.current.sessionCount)
    override val proPromptShownThisSession: Boolean get() = policy.current.proPromptShownThisSession
    override val interstitialShownThisSession: Boolean get() = policy.current.interstitialShownThisSession
}
