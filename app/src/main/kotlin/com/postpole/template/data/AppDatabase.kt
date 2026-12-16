package com.postpole.template.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(entities = [Item::class], version = AppDatabase.VERSION, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun itemDao(): ItemDao

    companion object {
        /** Single source of truth for the schema version; see "Changing the schema" in docs/NEW_APP.md. */
        const val VERSION = 1

        /** Every migration, one per version step (N -> N+1). Never replace these with a destructive fallback. */
        val MIGRATIONS: Array<Migration> = emptyArray()
    }
}
