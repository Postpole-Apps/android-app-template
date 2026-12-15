package com.postpole.core.consent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The single place future ad code checks before initializing an ads SDK or requesting an ad.
 * [canRequestAds] is false by default and becomes true only when the consent flow reports a
 * positive `canRequestAds()`. A failed or never-arriving consent callback reports nothing, so it
 * stays false.
 */
class AdsGate {
    private val _canRequestAds = MutableStateFlow(false)

    val canRequestAds: StateFlow<Boolean> = _canRequestAds.asStateFlow()

    /** Called by the consent flow with the UMP `canRequestAds()` result. */
    internal fun report(canRequestAds: Boolean) {
        _canRequestAds.value = canRequestAds
    }
}
