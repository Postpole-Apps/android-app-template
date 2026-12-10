package com.postpole.core.prompt

import com.postpole.core.analytics.CoreAnalytics

const val PRO_PROMPT_SHOWN = "pro_prompt_shown"
const val PRO_PROMPT_DISMISSED = "pro_prompt_dismissed"
const val PRO_PROMPT_CTA_TAP = "pro_prompt_cta_tap"

const val TRIGGER = "trigger"
const val SURFACE = "surface"
const val METHOD = "method"

/** Enum-only params: no free text, ids, counts or personal data. */
fun proPromptParams(
    trigger: ProPromptTriggerDef,
    surface: ProPromptSurface,
    method: ProPromptDismissMethod? = null,
): Map<String, Any> = buildMap {
    put(TRIGGER, trigger.id)
    put(SURFACE, surface.id)
    if (method != null) put(METHOD, method.id)
}

fun CoreAnalytics.logProPromptShown(trigger: ProPromptTriggerDef, surface: ProPromptSurface) =
    logEvent(PRO_PROMPT_SHOWN, proPromptParams(trigger, surface))

fun CoreAnalytics.logProPromptDismissed(
    trigger: ProPromptTriggerDef,
    surface: ProPromptSurface,
    method: ProPromptDismissMethod,
) = logEvent(PRO_PROMPT_DISMISSED, proPromptParams(trigger, surface, method))

fun CoreAnalytics.logProPromptCtaTap(trigger: ProPromptTriggerDef, surface: ProPromptSurface) =
    logEvent(PRO_PROMPT_CTA_TAP, proPromptParams(trigger, surface))
