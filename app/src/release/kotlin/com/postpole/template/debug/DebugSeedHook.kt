package com.postpole.template.debug

import android.content.Intent
import com.postpole.template.data.ItemDao

/** Release no-op. The real seeder exists only in `src/debug`. */
@Suppress("UNUSED_PARAMETER")
object DebugSeedHook {
    suspend fun onLaunch(intent: Intent?, dao: ItemDao) = Unit
}
