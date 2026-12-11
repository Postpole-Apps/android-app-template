package com.postpole.template

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.postpole.template.analytics.Analytics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LaunchLoggingTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeAnalytics : Analytics {
        val events = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()
        override fun logEvent(name: String, params: Map<String, Any>) { events += name }
        override fun recordNonFatal(throwable: Throwable) { errors += throwable }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
    }

    private class ThrowingDataStore(private val error: Throwable) : DataStore<Preferences> {
        override val data: Flow<Preferences> = emptyFlow()
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = throw error
    }

    @Test
    fun failingDataStoreDoesNotPropagateAndRecordsOneNonFatal() = runTest {
        val analytics = FakeAnalytics()
        val boom = IOException("disk full")
        logFirstLaunchIfNeeded(ThrowingDataStore(boom), analytics)
        assertEquals(listOf<Throwable>(boom), analytics.errors)
        assertEquals(emptyList<String>(), analytics.events) // first_launch skipped
    }

    @Test
    fun firstLaunchLoggedOnceOnHappyPath() = runTest {
        val analytics = FakeAnalytics()
        val store = PreferenceDataStoreFactory.create(scope = TestScope(testScheduler).backgroundScope) {
            File(tmp.root, "t.preferences_pb")
        }
        logFirstLaunchIfNeeded(store, analytics)
        logFirstLaunchIfNeeded(store, analytics)
        assertEquals(listOf("first_launch"), analytics.events)
        assertEquals(emptyList<Throwable>(), analytics.errors)
    }
}
