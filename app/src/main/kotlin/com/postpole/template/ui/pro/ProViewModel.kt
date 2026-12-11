package com.postpole.template.ui.pro

import android.app.Activity
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.postpole.template.ui.Routes
import androidx.lifecycle.viewModelScope
import com.postpole.template.billing.BillingRepository
import com.postpole.template.billing.BillingMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProViewModel @Inject constructor(
    private val billing: BillingRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    /** Where the user came from (`auto_<trigger>`), from the optional nav argument. */
    private val trigger: String? = savedStateHandle[Routes.PRO_TRIGGER_ARG]

    val isPro: StateFlow<Boolean> = billing.isPro
    val price: StateFlow<String?> = billing.price
    val pending: StateFlow<Boolean> = billing.pending
    val productUnavailable: StateFlow<Boolean> = billing.productUnavailable
    val messages: Flow<BillingMessage> = billing.messages

    fun buy(activity: Activity) {
        billing.launchPurchase(activity, trigger)
    }

    fun restore() {
        viewModelScope.launch { billing.restore() }
    }
}
