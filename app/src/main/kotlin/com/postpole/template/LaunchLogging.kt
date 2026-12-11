package com.postpole.template

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.postpole.template.analytics.Analytics
import com.postpole.template.analytics.AnalyticsEvents
import kotlin.coroutines.cancellation.CancellationException

private val LAUNCHED_BEFORE = booleanPreferencesKey("launched_before")

/**
 * Logs `first_launch` once per install. A DataStore failure is recorded as one non-fatal
 * and only skips the event; it never propagates. Cancellation is rethrown.
 */
internal suspend fun logFirstLaunchIfNeeded(dataStore: DataStore<Preferences>, analytics: Analytics) {
    var first = false
    try {
        dataStore.edit {
            if (it[LAUNCHED_BEFORE] != true) {
                first = true
                it[LAUNCHED_BEFORE] = true
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        analytics.recordNonFatal(e)
        return
    }
    if (first) analytics.logEvent(AnalyticsEvents.FIRST_LAUNCH)
}
