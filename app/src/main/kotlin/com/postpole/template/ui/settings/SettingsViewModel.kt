package com.postpole.template.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.template.billing.BillingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val billing: BillingRepository,
) : ViewModel() {
    val isPro: StateFlow<Boolean> = billing.isPro

    fun restore() {
        viewModelScope.launch { billing.restore() }
    }
}
