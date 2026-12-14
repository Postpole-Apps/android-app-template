package com.postpole.template.debug

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.template.data.AppDatabase
import com.postpole.template.data.BackupRepository
import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DebugSeederTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: ItemDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.itemDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun emptyTable_getsEightItems() = runBlocking {
        assertEquals(8, DebugSeeder(dao).seedIfEmpty())
        val items = dao.getAll()
        assertEquals(8, items.size)
        assertTrue(items.all { it.title.isNotBlank() && it.title.length <= BackupRepository.MAX_TITLE_CHARS })
    }

    @Test
    fun secondCall_addsNothing() = runBlocking {
        val seeder = DebugSeeder(dao)
        seeder.seedIfEmpty()
        assertEquals(0, seeder.seedIfEmpty())
        assertEquals(8, dao.getAll().size)
    }

    @Test
    fun existingUserData_isUntouched() = runBlocking {
        dao.insert(Item(title = "mine", createdAt = 1))
        assertEquals(0, DebugSeeder(dao).seedIfEmpty())
        assertEquals(listOf("mine"), dao.getAll().map { it.title })
    }
}
