package com.postpole.template.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.core.prompt.ActiveProPrompt
import com.postpole.core.prompt.ProPromptConfigSource
import com.postpole.core.prompt.ProPromptCoordinator
import com.postpole.core.prompt.ProPromptDismissMethod
import com.postpole.core.prompt.ProPromptPolicy
import com.postpole.core.review.ReviewPrompter
import com.postpole.template.data.BackupRepository
import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import com.postpole.template.prompt.HomeRestPoint
import com.postpole.template.prompt.ITEMS_THRESHOLD
import com.postpole.template.prompt.ProPrice
import com.postpole.template.prompt.TemplateProTrigger
import com.postpole.template.review.TemplateReviewTrigger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Cuts the string to [BackupRepository.MAX_TITLE_CHARS] UTF-16 chars (the unit the backup parser counts),
 * never leaving half of a surrogate pair at the end.
 */
internal fun String.clampToTitleLimit(): String {
    val max = BackupRepository.MAX_TITLE_CHARS
    if (length <= max) return this
    return substring(0, if (this[max - 1].isHighSurrogate()) max - 1 else max)
}

/** One-shot events for the Home screen. */
sealed interface HomeEvent {
    data class Deleted(val item: Item) : HomeEvent
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val dao: ItemDao,
    private val review: ReviewPrompter,
    private val policy: ProPromptPolicy,
    private val coordinator: ProPromptCoordinator,
    private val configSource: ProPromptConfigSource,
    proPrice: ProPrice,
) : ViewModel() {

    val items: StateFlow<List<Item>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The Pro card currently showing in Home's list header, or null. Held by the coordinator, so it survives rotation. */
    val activePrompt: StateFlow<ActiveProPrompt?> = coordinator.active

    /** The Play `formattedPrice`, null until loaded. */
    val price: StateFlow<String?> = proPrice.flow

    private val _reviewRequests = Channel<Unit>(Channel.CONFLATED)

    /** Emits when the UI should show the Play In-App Review sheet. */
    val reviewRequests: Flow<Unit> = _reviewRequests.receiveAsFlow()

    private val _events = Channel<HomeEvent>(Channel.BUFFERED)

    /** One-shot UI events such as [HomeEvent.Deleted]. */
    val events: Flow<HomeEvent> = _events.receiveAsFlow()

    /**
     * Saves a new item. The title is trimmed, then **truncated** to [BackupRepository.MAX_TITLE_CHARS] rather
     * than rejected, so a save never silently fails and an exported backup always re-imports. Blank titles
     * are ignored.
     */
    fun addItem(title: String, now: Long = System.currentTimeMillis()) {
        val trimmed = title.trim().clampToTitleLimit().trimEnd()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            dao.insert(Item(title = trimmed, createdAt = now))
            // First, so the flag is set even if a later read throws. It is valid only in this session.
            coordinator.markSaveCompleted()
            policy.onSaved(earnsQuietSession = false)
            val threshold = configSource.read(policy.app).thresholds.getValue(ITEMS_THRESHOLD.rcKey)
            val qualified = dao.getAll().size >= threshold
            if (qualified) policy.qualify(TemplateProTrigger.ITEMS_MILESTONE)
            // A save that just earned a Pro prompt doesn't also ask for a review in the same session.
            if (!qualified && review.requestIfEligible(TemplateReviewTrigger.ITEMS_SAVED)) {
                _reviewRequests.trySend(Unit)
            }
        }
    }

    /**
     * Call when Home is entered or re-entered (ON_RESUME). Shows the card only when a save completed earlier
     * in this session; at launch and on plain navigation it does nothing.
     */
    fun onHomeRestPoint() {
        viewModelScope.launch { coordinator.onRestPoint(HomeRestPoint) }
    }

    fun onPromptDismissed(prompt: ActiveProPrompt, method: ProPromptDismissMethod) {
        viewModelScope.launch { coordinator.onDismissed(prompt, method) }
    }

    /** Logs the tap and returns the Pro screen `trigger` (`auto_items_milestone`). */
    fun onPromptCta(prompt: ActiveProPrompt): String = coordinator.onCtaTapped(prompt)

    /** Deletes the row and emits [HomeEvent.Deleted]. Not a positive action for the review policy. */
    fun deleteItem(item: Item) {
        viewModelScope.launch {
            dao.delete(item)
            _events.trySend(HomeEvent.Deleted(item))
        }
    }

    /** Restores a deleted item with its original id and createdAt; no-op if the id already exists. */
    fun undoDelete(item: Item) {
        viewModelScope.launch { dao.insertIfAbsent(item) }
    }
}
