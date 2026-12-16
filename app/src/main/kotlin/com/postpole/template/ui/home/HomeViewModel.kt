package com.postpole.template.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.core.prompt.ActiveProPrompt
import com.postpole.core.prompt.ProPromptConfigSource
import com.postpole.core.prompt.ProPromptCoordinator
import com.postpole.core.prompt.ProPromptDismissMethod
import com.postpole.core.prompt.ProPromptPolicy
import com.postpole.core.review.ReviewPrompter
import com.postpole.template.analytics.Analytics
import com.postpole.template.data.BackupRepository
import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import com.postpole.template.prompt.HomeRestPoint
import com.postpole.template.prompt.ITEMS_THRESHOLD
import com.postpole.template.prompt.ProPrice
import com.postpole.template.prompt.ProTriggers
import com.postpole.template.prompt.TemplateProTrigger
import com.postpole.template.review.TemplateReviewTrigger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    private val proTriggers: ProTriggers,
    proPrice: ProPrice,
    private val analytics: Analytics,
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

    private val _hasError = MutableStateFlow(false)

    /** True while the generic "Something went wrong" message is pending. Cleared by [onErrorShown]. */
    val hasError: StateFlow<Boolean> = _hasError.asStateFlow()

    /** Call once the error message has been shown, so it is not shown again (e.g. after rotation). */
    fun onErrorShown() {
        _hasError.value = false
    }

    /**
     * Runs [block] in [viewModelScope]. Any non-cancellation failure is recorded as a non-fatal and
     * surfaced through [hasError] instead of crashing; [CancellationException] is rethrown.
     */
    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                analytics.recordNonFatal(e)
                _hasError.value = true
            }
        }
    }

    /**
     * Adds an item. The title is trimmed, then **truncated** to [BackupRepository.MAX_TITLE_CHARS] (rather than
     * rejected) so a saved item can always be exported and restored. Blank titles are ignored.
     */
    fun addItem(title: String, now: Long = System.currentTimeMillis()) {
        val trimmed = title.trim().take(BackupRepository.MAX_TITLE_CHARS).trimEnd()
        if (trimmed.isEmpty()) return
        launchSafely {
            dao.insert(Item(title = trimmed, createdAt = now))
            // First, so the flag is set even if a later read throws. It is valid only in this session.
            coordinator.markSaveCompleted()
            policy.onSaved(earnsQuietSession = false)
            val threshold = configSource.read(policy.app).thresholds.getValue(ITEMS_THRESHOLD.rcKey)
            val qualified = dao.getAll().size >= threshold
            if (qualified) proTriggers.qualify(TemplateProTrigger.ITEMS_MILESTONE)
            // A save that just earned a Pro prompt doesn't also ask for a review in the same session.
            if (!qualified && review.requestIfEligible(TemplateReviewTrigger.ITEMS_SAVED)) {
                _reviewRequests.trySend(Unit)
            }
        }
    }

    /**
     * Renames [item]. Trimmed and truncated to [BackupRepository.MAX_TITLE_CHARS] like [addItem]; a blank or
     * unchanged result does nothing. Only the title changes. Not a positive action for the review policy.
     */
    fun renameItem(item: Item, title: String) {
        val trimmed = title.trim().take(BackupRepository.MAX_TITLE_CHARS).trimEnd()
        if (trimmed.isEmpty() || trimmed == item.title) return
        launchSafely { dao.updateTitle(item.id, trimmed) }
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
        launchSafely {
            dao.delete(item)
            _events.trySend(HomeEvent.Deleted(item))
        }
    }

    /** Restores a deleted item with its original id and createdAt; no-op if the id already exists. */
    fun undoDelete(item: Item) {
        launchSafely { dao.insertIfAbsent(item) }
    }
}
