package com.postpole.template

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.postpole.template.analytics.Analytics
import com.postpole.template.analytics.AnalyticsEvents
import kotlin.coroutines.cancellation.CancellationException

/** Logs `app_open` on every start and `first_launch` once per install. Never throws on a storage failure. */
internal class LaunchLogger(
    private val analytics: Analytics,
    private val dataStore: DataStore<Preferences>,
) {
    fun logAppOpen() = analytics.logEvent(AnalyticsEvents.APP_OPEN)

    /** A failing DataStore write skips only `first_launch`; the failure is recorded as a non-fatal. */
    suspend fun logFirstLaunchIfNeeded() {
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

    private companion object {
        val LAUNCHED_BEFORE = booleanPreferencesKey("launched_before")
    }
}
