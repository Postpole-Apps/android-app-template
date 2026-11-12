package com.postpole.template.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val dao: ItemDao,
) : ViewModel() {

    val items: StateFlow<List<Item>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addItem(title: String, now: Long = System.currentTimeMillis()) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { dao.insert(Item(title = trimmed, createdAt = now)) }
    }
}
