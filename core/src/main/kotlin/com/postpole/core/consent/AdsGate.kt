package com.postpole.core.consent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single guard for any ad or ads-SDK call. [canRequestAds] is false by default and becomes true
 * only after the consent flow reports `canRequestAds()`. An error or a callback that never
 * arrives never reports anything, so it stays false. Make this a singleton.
 */
class AdsGate {
    private val _canRequestAds = MutableStateFlow(false)

    val canRequestAds: StateFlow<Boolean> = _canRequestAds.asStateFlow()

    /** Called by [ConsentManager] with the consent flow's latest `canRequestAds()` result. */
    internal fun report(canRequestAds: Boolean) {
        _canRequestAds.value = canRequestAds
    }
}
