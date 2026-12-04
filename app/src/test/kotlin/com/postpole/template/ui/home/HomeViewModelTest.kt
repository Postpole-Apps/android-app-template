package com.postpole.template.ui.home

import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.postpole.template.review.ReviewPrompter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private class FakeDao : ItemDao {
        val state = MutableStateFlow<List<Item>>(emptyList())
        override fun observeAll(): Flow<List<Item>> = state
        override suspend fun getAll(): List<Item> = state.value.sortedBy { it.id }
        override suspend fun insert(item: Item): Long {
            val id = state.value.size + 1L
            state.value = listOf(item.copy(id = id)) + state.value
            return id
        }
        override suspend fun insertIfAbsent(item: Item): Long {
            if (state.value.any { it.id == item.id }) return -1
            state.value = (state.value + item).sortedWith(
                compareByDescending<Item> { it.createdAt }.thenByDescending { it.id },
            )
            return item.id
        }
        override suspend fun insertAll(items: List<Item>) {
            state.value = items + state.value
        }
        override suspend fun deleteAll() {
            state.value = emptyList()
        }
        override suspend fun delete(item: Item) {
            state.value = state.value.filterNot { it.id == item.id }
        }
    }

    private class FakeReview(var prompt: Boolean = false) : ReviewPrompter {
        var actions = 0
        override suspend fun recordPositiveAction(): Boolean {
            actions++
            return prompt
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun addItem_trimsAndInserts() = runTest {
        val dao = FakeDao()
        val vm = HomeViewModel(dao, FakeReview())
        vm.addItem("  hello  ", now = 42)
        assertEquals(listOf("hello"), dao.state.value.map { it.title })
        assertEquals(42L, dao.state.value.single().createdAt)
    }

    @Test
    fun addItem_ignoresBlank() = runTest {
        val dao = FakeDao()
        val review = FakeReview()
        val vm = HomeViewModel(dao, review)
        vm.addItem("   ")
        assertEquals(emptyList<Item>(), dao.state.value)
        assertEquals(0, review.actions)
    }

    @Test
    fun addItem_requestsReviewWhenPolicyAllows() = runTest {
        val vm = HomeViewModel(FakeDao(), FakeReview(prompt = true))
        vm.addItem("a")
        vm.reviewRequests.first()
    }

    @Test
    fun deleteItem_removesRowAndEmitsDeleted() = runTest {
        val dao = FakeDao()
        val vm = HomeViewModel(dao, FakeReview())
        vm.addItem("a", now = 1)
        val item = dao.state.value.single()
        vm.deleteItem(item)
        assertEquals(emptyList<Item>(), dao.state.value)
        assertEquals(HomeEvent.Deleted(item), vm.events.first())
    }

    @Test
    fun undoDelete_restoresIdAndCreatedAt_secondUndoIsNoOp() = runTest {
        val dao = FakeDao()
        val vm = HomeViewModel(dao, FakeReview())
        vm.addItem("a", now = 1)
        vm.addItem("b", now = 2)
        val a = dao.state.value.first { it.title == "a" }
        vm.deleteItem(a)
        vm.undoDelete(a)
        vm.undoDelete(a)
        assertEquals(listOf("b", "a"), dao.state.value.map { it.title })
        assertEquals(a, dao.state.value.last())
    }

    @Test
    fun deleteItem_doesNotRecordPositiveAction() = runTest {
        val dao = FakeDao()
        val review = FakeReview()
        val vm = HomeViewModel(dao, review)
        vm.addItem("a", now = 1)
        val before = review.actions
        vm.deleteItem(dao.state.value.single())
        assertEquals(before, review.actions)
    }
}
