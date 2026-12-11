package com.postpole.template.ui.settings

import android.app.Activity
import androidx.lifecycle.ViewModel
import com.postpole.core.consent.ConsentEvent
import com.postpole.core.consent.ConsentManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Backs Settings' "Privacy options" row, which UMP requires only in some regions. */
@HiltViewModel
class PrivacyOptionsViewModel @Inject constructor(
    private val consent: ConsentManager,
) : ViewModel() {
    val required: StateFlow<Boolean> = consent.privacyOptionsRequired
    val events: Flow<ConsentEvent> = consent.events

    fun open(activity: Activity) = consent.showPrivacyOptions(activity)
}
