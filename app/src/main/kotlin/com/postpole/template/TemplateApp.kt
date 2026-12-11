package com.postpole.template

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.postpole.core.prompt.ProPromptPolicy
import com.postpole.template.analytics.Analytics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.postpole.template.analytics.AnalyticsEvents
import com.postpole.template.billing.BillingRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class TemplateApp : Application() {
    @Inject lateinit var billing: BillingRepository
    @Inject lateinit var analytics: Analytics
    @Inject lateinit var dataStore: DataStore<Preferences>
    @Inject lateinit var proPromptPolicy: ProPromptPolicy

    // One at a time, in order, so session start / foreground / background never interleave.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    override fun onCreate() {
        super.onCreate()
        billing.start()
        logLaunch()
        startProPromptSession()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    billing.onForeground()
                    sessionScope.launch { proPromptPolicy.onForegrounded() }
                }

                override fun onStop(owner: LifecycleOwner) {
                    sessionScope.launch { proPromptPolicy.onBackgrounded() }
                }
            },
        )
    }

    /** A cold start is a new session. A return after 30 minutes or more is one too (see the observer). */
    private fun startProPromptSession() {
        sessionScope.launch { proPromptPolicy.startSession() }
    }

    private fun logLaunch() {
        analytics.logEvent(AnalyticsEvents.APP_OPEN)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var first = false
            dataStore.edit {
                if (it[LAUNCHED_BEFORE] != true) {
                    first = true
                    it[LAUNCHED_BEFORE] = true
                }
            }
            if (first) analytics.logEvent(AnalyticsEvents.FIRST_LAUNCH)
        }
    }

    private companion object {
        val LAUNCHED_BEFORE = booleanPreferencesKey("launched_before")
    }
}
