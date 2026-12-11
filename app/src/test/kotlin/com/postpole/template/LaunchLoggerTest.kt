package com.postpole.template

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.postpole.template.analytics.Analytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LaunchLoggerTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeAnalytics : Analytics {
        val events = mutableListOf<String>()
        val nonFatals = mutableListOf<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name
        }
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
    }

    private val failingStore = object : DataStore<Preferences> {
        override val data: Flow<Preferences> = emptyFlow()
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            throw IOException("disk full")
    }

    @Test
    fun failingDataStore_doesNotPropagate_stillLogsAppOpen_recordsOneNonFatal() = runBlocking {
        val analytics = FakeAnalytics()
        val logger = LaunchLogger(analytics, failingStore)
        logger.logAppOpen()
        logger.logFirstLaunchIfNeeded()
        assertEquals(listOf("app_open"), analytics.events)
        assertEquals(1, analytics.nonFatals.size)
    }

    @Test
    fun happyPath_firstLaunchOncePerInstall() = runBlocking {
        val analytics = FakeAnalytics()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) {
            File(tmp.root, "p.preferences_pb")
        }
        val logger = LaunchLogger(analytics, store)
        repeat(2) {
            logger.logAppOpen()
            logger.logFirstLaunchIfNeeded()
        }
        scope.cancel()
        assertEquals(listOf("app_open", "first_launch", "app_open"), analytics.events)
        assertEquals(0, analytics.nonFatals.size)
    }
}
