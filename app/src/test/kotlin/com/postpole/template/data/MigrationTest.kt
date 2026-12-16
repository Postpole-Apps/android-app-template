package com.postpole.template.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Opens a v1 database, inserts rows, migrates to the current version and checks the rows survive. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrateFirstVersionToCurrent_keepsRows() {
        val name = "migration-test"
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("INSERT INTO items (id, title, createdAt) VALUES (1, 'first', 100)")
            db.execSQL("INSERT INTO items (id, title, createdAt) VALUES (2, 'second', 200)")
        }

        helper.runMigrationsAndValidate(name, AppDatabase.VERSION, true, *AppDatabase.MIGRATIONS).use { db ->
            db.query("SELECT id, title, createdAt FROM items ORDER BY id").use { c ->
                val rows = buildList {
                    while (c.moveToNext()) add(Triple(c.getLong(0), c.getString(1), c.getLong(2)))
                }
                assertEquals(listOf(Triple(1L, "first", 100L), Triple(2L, "second", 200L)), rows)
            }
        }
    }
}
