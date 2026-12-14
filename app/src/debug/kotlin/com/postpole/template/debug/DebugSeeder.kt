package com.postpole.template.debug

import com.postpole.template.data.BackupRepository
import com.postpole.template.data.Item
import com.postpole.template.data.ItemDao

/**
 * Debug-only: inserts sample items so store screenshots have a realistic Home screen.
 * Lives in `src/debug`, so it is never compiled into release builds.
 */
class DebugSeeder(private val dao: ItemDao, private val now: () -> Long = System::currentTimeMillis) {

    /** Inserts [SAMPLE_TITLES] only if the table is empty. Returns the number of rows inserted. */
    suspend fun seedIfEmpty(): Int {
        if (dao.getAll().isNotEmpty()) return 0
        val base = now()
        // Distinct createdAt values so the order is stable in screenshots.
        val items = SAMPLE_TITLES.mapIndexed { index, title ->
            Item(title = title.take(BackupRepository.MAX_TITLE_CHARS), createdAt = base - index * MINUTE_MS)
        }
        dao.insertAll(items)
        return items.size
    }

    companion object {
        private const val MINUTE_MS = 60_000L

        val SAMPLE_TITLES = listOf(
            "Buy groceries",
            "Book dentist appointment",
            "Call Mom on Sunday",
            "Finish quarterly report",
            "Renew car insurance",
            "Water the plants",
            "Plan weekend hike",
            "Read two chapters",
        )
    }
}
