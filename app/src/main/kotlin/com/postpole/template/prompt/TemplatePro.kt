package com.postpole.template.prompt

import com.postpole.core.prompt.ProPromptAppConfig
import com.postpole.core.prompt.ProPromptRestPoint
import com.postpole.core.prompt.ProPromptSurface
import com.postpole.core.prompt.ProPromptThreshold
import com.postpole.core.prompt.ProPromptTriggerDef
import com.postpole.core.prompt.RemoveAdsPolicy
import com.postpole.core.prompt.ui.ProPromptContent
import com.postpole.template.R
import kotlinx.coroutines.flow.StateFlow

/** The template's sample trigger. An app replaces this enum with the triggers Monetisation specified. */
enum class TemplateProTrigger(
    override val id: String,
    override val defaultSurface: ProPromptSurface,
) : ProPromptTriggerDef {
    ITEMS_MILESTONE("items_milestone", ProPromptSurface.CARD),
}

/** Remote Config key `tpl_auto_items_threshold`: default 10, clamped to 5..25 in code. */
val ITEMS_THRESHOLD = ProPromptThreshold(rcKey = "tpl_auto_items_threshold", default = 10, min = 5, max = 25)

val TemplateProPromptConfig = ProPromptAppConfig(
    triggers = TemplateProTrigger.entries,
    thresholds = listOf(ITEMS_THRESHOLD),
    removeAdsPolicy = RemoveAdsPolicy.CARD_ONLY,
)

/** The Play price (`ProductDetails.formattedPrice`), null until loaded. Wrapped so Hilt can inject it. */
class ProPrice(val flow: StateFlow<String?>)

/** Home is a main screen with a card slot (the list header) and no sheet host. */
val HomeRestPoint = ProPromptRestPoint(id = "home", hasCardSlot = true, hasSheetHost = false)

fun contentFor(trigger: ProPromptTriggerDef): ProPromptContent = when (trigger) {
    TemplateProTrigger.ITEMS_MILESTONE -> ProPromptContent(
        title = R.string.pro_auto_items_title,
        body = R.string.pro_auto_items_body,
        bodyNoPrice = R.string.pro_auto_items_body_no_price,
        benefits = listOf(R.string.pro_feature_1, R.string.pro_feature_2),
    )
    else -> error("No copy for trigger ${trigger.id}")
}
