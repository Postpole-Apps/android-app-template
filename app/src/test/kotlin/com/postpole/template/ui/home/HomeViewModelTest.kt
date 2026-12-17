package com.postpole.template.ui.home

import com.postpole.template.analytics.Analytics
import com.postpole.core.prompt.DAY_MS
import com.postpole.core.prompt.InMemoryProPromptStateStore
import com.postpole.core.prompt.ProAccess
import com.postpole.core.prompt.ProPromptCoordinator
import com.postpole.core.prompt.ProPromptPolicy
import com.postpole.core.prompt.ProPromptState
import com.postpole.core.prompt.ProPromptSurface
import com.postpole.core.prompt.SESSION_GAP_MS
import com.postpole.core.prompt.StaticProPromptConfig
import com.postpole.core.review.ReviewTriggerDef
import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import com.postpole.template.prompt.ITEMS_THRESHOLD
import com.postpole.template.prompt.ProPrice
import com.postpole.template.prompt.ProTriggers
import com.postpole.template.prompt.TemplateProPromptConfig
import com.postpole.template.prompt.TemplateProTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.postpole.core.review.ReviewPrompter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private class FakeDao : ItemDao {
        val state = MutableStateFlow<List<Item>>(emptyList())

        /** When set, every write throws it (simulates a database failure). */
        var failure: Throwable? = null
        override fun observeAll(): Flow<List<Item>> = state
        override suspend fun getAll(): List<Item> = state.value.sortedBy { it.id }
        override suspend fun insert(item: Item): Long {
            failure?.let { throw it }
            val id = state.value.size + 1L
            state.value = listOf(item.copy(id = id)) + state.value
            return id
        }
        override suspend fun insertIfAbsent(item: Item): Long {
            failure?.let { throw it }
            if (state.value.any { it.id == item.id }) return -1
            state.value = (state.value + item)
                .sortedWith(compareByDescending<Item> { it.createdAt }.thenByDescending { it.id })
            return item.id
        }
        override suspend fun insertAll(items: List<Item>) {
            state.value = items + state.value
        }
        override suspend fun deleteAll() {
            state.value = emptyList()
        }
        override suspend fun delete(item: Item) {
            failure?.let { throw it }
            state.value = state.value.filterNot { it.id == item.id }
        }
        override suspend fun updateTitle(id: Long, title: String) {
            failure?.let { throw it }
            state.value = state.value.map { if (it.id == id) it.copy(title = title) else it }
        }
    }

    private class FakeReview(var prompt: Boolean = false) : ReviewPrompter {
        val requests = mutableListOf<ReviewTriggerDef>()
        override suspend fun requestIfEligible(trigger: ReviewTriggerDef): Boolean {
            requests += trigger
            return prompt
        }
    }

    private class RecordingAnalytics : Analytics {
        val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
        val nonFatals = CopyOnWriteArrayList<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }
    }

    /** A Home view model over a real policy and coordinator, driven by a fake clock. */
    private class Rig(
        session: Int = 2,
        val dao: FakeDao = FakeDao(),
        val review: FakeReview = FakeReview(),
    ) {
        var now = 100 * DAY_MS
        val analytics = RecordingAnalytics()
        val access = MutableStateFlow<ProAccess?>(ProAccess.FREE)
        val policy = ProPromptPolicy(
            clock = { now },
            store = InMemoryProPromptStateStore(ProPromptState(sessionCount = session - 1, installedAt = now - 30 * DAY_MS)),
            app = TemplateProPromptConfig,
        )
        val coordinator = ProPromptCoordinator(policy, StaticProPromptConfig, analytics, access)
        val proTriggers = ProTriggers(policy::qualify, access, analytics)
        val vm = HomeViewModel(dao, review, policy, coordinator, StaticProPromptConfig, proTriggers, ProPrice(MutableStateFlow(null)), analytics)

        suspend fun start() = apply { policy.startSession() }

        fun addItems(n: Int) = repeat(n) { vm.addItem("item $it", now = it.toLong()) }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun addItem_trimsAndInserts() = runTest {
        val r = Rig().start()
        r.vm.addItem("  hello  ", now = 42)
        assertEquals(listOf("hello"), r.dao.state.value.map { it.title })
        assertEquals(42L, r.dao.state.value.single().createdAt)
    }

    @Test
    fun addItem_ignoresBlank() = runTest {
        val r = Rig().start()
        r.vm.addItem("   ")
        assertEquals(emptyList<Item>(), r.dao.state.value)
        assertEquals(0, r.review.requests.size)
        assertEquals(false, r.coordinator.consumeSaveCompleted())
    }

    @Test
    fun addItem_truncatesOverLongTitleToMax() = runTest {
        val r = Rig().start()
        r.vm.addItem("a".repeat(600))
        assertEquals(listOf("a".repeat(500)), r.dao.state.value.map { it.title })
    }

    @Test
    fun addItem_keepsTitleAtExactlyMax() = runTest {
        val r = Rig().start()
        r.vm.addItem("b".repeat(500))
        assertEquals(listOf("b".repeat(500)), r.dao.state.value.map { it.title })
    }

    @Test
    fun addItem_requestsReviewWhenPolicyAllows() = runTest {
        val r = Rig(review = FakeReview(prompt = true)).start()
        r.vm.addItem("a")
        r.vm.reviewRequests.first()
        assertEquals(listOf("items_saved"), r.review.requests.map { it.id })
    }

    @Test
    fun deleteItem_removesRowAndEmitsDeleted() = runTest {
        val r = Rig().start()
        val item = Item(id = 5, title = "a", createdAt = 10)
        r.dao.state.value = listOf(item)
        r.vm.deleteItem(item)
        assertEquals(emptyList<Item>(), r.dao.state.value)
        assertEquals(HomeEvent.Deleted(item), r.vm.events.first())
    }

    @Test
    fun undoDelete_restoresIdAndCreatedAtInPlace() = runTest {
        val r = Rig().start()
        val newer = Item(id = 3, title = "new", createdAt = 30)
        val target = Item(id = 2, title = "mid", createdAt = 20)
        val older = Item(id = 1, title = "old", createdAt = 10)
        r.dao.state.value = listOf(newer, target, older)
        r.vm.deleteItem(target)
        r.vm.undoDelete(target)
        assertEquals(listOf(newer, target, older), r.dao.state.value)
    }

    @Test
    fun undoDelete_twiceOrWithExistingId_isNoOp() = runTest {
        val r = Rig().start()
        val item = Item(id = 7, title = "a", createdAt = 1)
        r.dao.state.value = listOf(item)
        r.vm.deleteItem(item)
        r.vm.undoDelete(item)
        r.vm.undoDelete(item)
        assertEquals(listOf(item), r.dao.state.value)
        r.vm.undoDelete(item.copy(title = "other"))
        assertEquals(listOf(item), r.dao.state.value)
    }

    @Test
    fun deleteItem_doesNotRecordPositiveAction() = runTest {
        val r = Rig(review = FakeReview(prompt = true)).start()
        val item = Item(id = 1, title = "a", createdAt = 1)
        r.dao.state.value = listOf(item)
        r.vm.deleteItem(item)
        r.vm.undoDelete(item)
        assertEquals(0, r.review.requests.size)
        assertEquals(false, r.coordinator.consumeSaveCompleted())
    }

    // ---- Rename ----

    private fun Rig.seed(title: String = "old"): Item =
        Item(id = 4, title = title, createdAt = 77).also { dao.state.value = listOf(it) }

    @Test
    fun renameItem_updatesOnlyTitle() = runTest {
        val r = Rig().start()
        val item = r.seed()
        r.vm.renameItem(item, "  new  ")
        assertEquals(listOf(Item(id = 4, title = "new", createdAt = 77)), r.dao.state.value)
    }

    @Test
    fun renameItem_blankOrUnchanged_doesNothing() = runTest {
        val r = Rig().start()
        val item = r.seed()
        r.dao.failure = IllegalStateException("must not write")
        r.vm.renameItem(item, "   ")
        r.vm.renameItem(item, "")
        r.vm.renameItem(item, " old ")
        assertEquals(listOf(item), r.dao.state.value)
        assertTrue(r.analytics.nonFatals.isEmpty())
        assertEquals(false, r.vm.hasError.value)
    }

    @Test
    fun renameItem_truncatesOverLongTitleToMax() = runTest {
        val r = Rig().start()
        val item = r.seed()
        r.vm.renameItem(item, "a".repeat(600))
        assertEquals("a".repeat(500), r.dao.state.value.single().title)
    }

    @Test
    fun renameItem_doesNotRecordPositiveAction() = runTest {
        val r = Rig(review = FakeReview(prompt = true)).start()
        val item = r.seed()
        r.vm.renameItem(item, "new")
        assertEquals(0, r.review.requests.size)
        assertEquals(false, r.coordinator.consumeSaveCompleted())
        assertTrue(r.policy.current.pending.isEmpty())
    }

    @Test
    fun renameItem_daoThrows_recordsNonFatalAndSetsMessage() = runTest {
        val r = Rig().start()
        val item = r.seed()
        val boom = IllegalStateException("disk full")
        r.dao.failure = boom
        r.vm.renameItem(item, "new")
        assertEquals(listOf<Throwable>(boom), r.analytics.nonFatals.toList())
        assertTrue(r.vm.hasError.value)
        assertEquals(listOf(item), r.dao.state.value)
    }

    // ---- Crash safety ----

    @Test
    fun addItem_daoThrows_recordsOneNonFatalAndSetsThenClearsMessage() = runTest {
        val r = Rig().start()
        val boom = IllegalStateException("disk full")
        r.dao.failure = boom
        r.vm.addItem("a")
        assertEquals(listOf<Throwable>(boom), r.analytics.nonFatals.toList())
        assertTrue(r.vm.hasError.value)
        r.vm.onErrorShown()
        assertEquals(false, r.vm.hasError.value)
        assertEquals(1, r.analytics.nonFatals.size)
    }

    @Test
    fun deleteItem_daoThrows_noCrashNoDeletedEvent() = runTest {
        val r = Rig().start()
        val item = Item(id = 1, title = "a", createdAt = 1)
        r.dao.state.value = listOf(item)
        r.dao.failure = IllegalStateException("boom")
        r.vm.deleteItem(item)
        assertEquals(1, r.analytics.nonFatals.size)
        assertTrue(r.vm.hasError.value)
        r.dao.failure = null
        r.vm.deleteItem(item)
        assertEquals(HomeEvent.Deleted(item), r.vm.events.first())
    }

    @Test
    fun undoDelete_daoThrows_recordsOneNonFatalAndSetsMessage() = runTest {
        val r = Rig().start()
        r.dao.failure = IllegalStateException("boom")
        r.vm.undoDelete(Item(id = 1, title = "a", createdAt = 1))
        assertEquals(1, r.analytics.nonFatals.size)
        assertTrue(r.vm.hasError.value)
    }

    @Test
    fun cancellation_isNotSwallowedOrReported() = runTest {
        val r = Rig().start()
        r.dao.failure = CancellationException("cancelled")
        r.vm.addItem("a")
        assertTrue(r.analytics.nonFatals.isEmpty())
        assertEquals(false, r.vm.hasError.value)
    }

    // ---- Pro prompt ----

    @Test
    fun itemsMilestone_returnToHomeAfterSave_showsCard() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default)
        r.vm.onHomeRestPoint()
        val prompt = r.vm.activePrompt.value
        assertNotNull(prompt)
        assertEquals(TemplateProTrigger.ITEMS_MILESTONE, prompt!!.trigger)
        assertEquals(ProPromptSurface.CARD, prompt.surface)
        assertEquals(
            listOf("pro_prompt_shown" to mapOf("trigger" to "items_milestone", "surface" to "card")),
            r.analytics.events.toList(),
        )
    }

    @Test
    fun itemsMilestone_belowThreshold_showsNothing() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default - 1)
        r.vm.onHomeRestPoint()
        assertNull(r.vm.activePrompt.value)
        assertTrue(r.policy.current.pending.isEmpty())
    }

    @Test
    fun coldStart_noCard() = runTest {
        // Ten items already exist and the milestone is pending, but no save happened in this session.
        val r = Rig(session = 3, dao = FakeDao().also { dao -> dao.state.value = List(12) { Item(it + 1L, "i$it", it.toLong()) } }).start()
        r.policy.qualify(TemplateProTrigger.ITEMS_MILESTONE)
        r.vm.onHomeRestPoint()
        assertNull(r.vm.activePrompt.value)
        assertTrue(r.analytics.events.isEmpty())
    }

    @Test
    fun firstSession_noCard() = runTest {
        val r = Rig(session = 1).start()
        r.addItems(ITEMS_THRESHOLD.default)
        r.vm.onHomeRestPoint()
        assertNull(r.vm.activePrompt.value)
    }

    @Test
    fun saveInEarlierSession_noCardOnFirstRestPointOfLaterSession() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default)
        r.policy.onBackgrounded()
        r.now += SESSION_GAP_MS
        r.policy.onForegrounded()
        r.vm.onHomeRestPoint()
        assertNull(r.vm.activePrompt.value)
        assertTrue(TemplateProTrigger.ITEMS_MILESTONE.id in r.policy.current.pending)
    }

    @Test
    fun ctaOpensProWithAutoTrigger() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default)
        r.vm.onHomeRestPoint()
        val prompt = r.vm.activePrompt.value!!
        assertEquals("auto_items_milestone", r.vm.onPromptCta(prompt))
        assertEquals("pro_prompt_cta_tap", r.analytics.events.last().first)
        assertNull(r.vm.activePrompt.value)
    }

    @Test
    fun dismissingTheCard_clearsIt() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default)
        r.vm.onHomeRestPoint()
        r.vm.onPromptDismissed(r.vm.activePrompt.value!!, com.postpole.core.prompt.ProPromptDismissMethod.NOT_NOW)
        assertNull(r.vm.activePrompt.value)
        assertEquals(1, r.policy.current.cardDismissals[TemplateProTrigger.ITEMS_MILESTONE.id])
    }

    @Test
    fun proOwner_neverSeesTheCard() = runTest {
        val r = Rig(session = 2).start()
        r.access.value = ProAccess.PRO_OWNER
        r.addItems(ITEMS_THRESHOLD.default)
        r.vm.onHomeRestPoint()
        assertNull(r.vm.activePrompt.value)
    }

    @Test
    fun itemsMilestone_qualifiesExactlyAtThreshold() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default - 1)
        assertTrue(r.policy.current.pending.isEmpty())
        r.addItems(1)
        assertEquals(listOf(TemplateProTrigger.ITEMS_MILESTONE.id), r.policy.current.pending.keys.toList())
    }

    @Test
    fun saveThatQualifiesTheMilestone_doesNotAlsoAskForReview() = runTest {
        val r = Rig(session = 2).start()
        r.addItems(ITEMS_THRESHOLD.default - 1)
        assertEquals(ITEMS_THRESHOLD.default - 1, r.review.requests.size)
        r.addItems(1)
        assertEquals(ITEMS_THRESHOLD.default - 1, r.review.requests.size)
    }
}
