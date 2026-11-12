package com.postpole.template.ui.home

import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
        override suspend fun insert(item: Item): Long {
            val id = state.value.size + 1L
            state.value = listOf(item.copy(id = id)) + state.value
            return id
        }
        override suspend fun delete(item: Item) {
            state.value = state.value.filterNot { it.id == item.id }
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun addItem_trimsAndInserts() = runTest {
        val dao = FakeDao()
        val vm = HomeViewModel(dao)
        vm.addItem("  hello  ", now = 42)
        assertEquals(listOf("hello"), dao.state.value.map { it.title })
        assertEquals(42L, dao.state.value.single().createdAt)
    }

    @Test
    fun addItem_ignoresBlank() = runTest {
        val dao = FakeDao()
        val vm = HomeViewModel(dao)
        vm.addItem("   ")
        assertEquals(emptyList<Item>(), dao.state.value)
    }
}
