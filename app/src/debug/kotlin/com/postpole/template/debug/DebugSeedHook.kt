package com.postpole.template.debug

import android.content.Intent
import com.postpole.template.data.ItemDao

object DebugSeedHook {
    const val EXTRA_SEED_DEMO = "seed_demo"

    /** Seeds demo items when the launch intent has `seed_demo=true`. */
    suspend fun onLaunch(intent: Intent?, dao: ItemDao) {
        if (intent?.getBooleanExtra(EXTRA_SEED_DEMO, false) == true) DebugSeeder(dao).seedIfEmpty()
    }
}
