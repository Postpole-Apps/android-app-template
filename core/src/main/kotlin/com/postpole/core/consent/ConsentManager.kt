package com.postpole.core.consent

import android.app.Activity
import android.content.Context
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform
import com.postpole.core.analytics.CoreAnalytics
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import java.util.concurrent.atomic.AtomicBoolean

class ConsentException(val code: Int, message: String) : Exception("UMP error $code: $message")

/** The UMP form calls, behind an interface so tests need no Google Play services. */
interface ConsentForms {
    /** Shows the consent form only when one is required. [onDismissed] gets null on success. */
    fun loadAndShowIfRequired(activity: Activity, onDismissed: (ConsentException?) -> Unit)

    fun showPrivacyOptions(activity: Activity, onDismissed: (ConsentException?) -> Unit)
}

object UmpConsentForms : ConsentForms {
    override fun loadAndShowIfRequired(activity: Activity, onDismissed: (ConsentException?) -> Unit) {
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { onDismissed(it?.toException()) }
    }

    override fun showPrivacyOptions(activity: Activity, onDismissed: (ConsentException?) -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { onDismissed(it?.toException()) }
    }

    private fun FormError.toException() = ConsentException(errorCode, message)
}

enum class ConsentEvent { PRIVACY_OPTIONS_UNAVAILABLE }

/** Called at most once per process, and only once [ConsentInformation.canRequestAds] is true. */
fun interface AdsInitializer {
    fun initialize(maxContentRating: String)
}

/**
 * UMP consent. Never blocks the app: [gatherConsent] returns immediately and everything arrives by
 * callback. No ad request may happen before [canRequestAds] is true. Make this a singleton.
 */
class ConsentManager(
    private val info: ConsentInformation,
    private val forms: ConsentForms,
    private val ads: AdsInitializer,
    private val analytics: CoreAnalytics,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxContentRating: () -> String = { "PG" },
) {
    private val adsInitialized = AtomicBoolean(false)
    private val lock = Any()
    private var gatherStartedAt: Long? = null
    private var generation = 0
    private val _privacyOptionsRequired = MutableStateFlow(false)
    private val _events = Channel<ConsentEvent>(Channel.BUFFERED)

    /** True when the Settings "Privacy options" row must be shown. */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired.asStateFlow()

    val events: Flow<ConsentEvent> = _events.receiveAsFlow()

    /** Observable guard for ad code: true only once consent allows ad requests. */
    val adsGate = AdsGate()

    fun canRequestAds(): Boolean = info.canRequestAds()

    /** Updates consent state and shows the form when required. Safe to call on every launch. */
    fun gatherConsent(activity: Activity, params: ConsentRequestParameters) {
        // Consent from an earlier session may already allow ads.
        sync()
        // A gather whose UMP callback never arrives is abandoned after GATHER_TIMEOUT_MS, so it
        // cannot block later calls for the rest of the process. Its late callback is then ignored.
        val attempt = synchronized(lock) {
            val started = gatherStartedAt
            if (started != null && clock() - started < GATHER_TIMEOUT_MS) return
            gatherStartedAt = clock()
            ++generation
        }
        try {
            info.requestConsentInfoUpdate(
                activity,
                params,
                {
                    forms.loadAndShowIfRequired(activity) { error ->
                        if (error != null) analytics.recordNonFatal(error)
                        sync()
                        finish(attempt)
                    }
                },
                { error ->
                    analytics.recordNonFatal(ConsentException(error.errorCode, error.message))
                    finish(attempt)
                },
            )
        } catch (t: Throwable) {
            finish(attempt)
            analytics.recordNonFatal(t)
        }
    }

    private fun finish(attempt: Int) = synchronized(lock) {
        if (generation == attempt) gatherStartedAt = null
    }

    /** Re-reads the consent state (e.g. after returning from the privacy options form). */
    fun refresh() = sync()

    fun showPrivacyOptions(activity: Activity) {
        forms.showPrivacyOptions(activity) { error ->
            if (error != null) {
                analytics.recordNonFatal(error)
                _events.trySend(ConsentEvent.PRIVACY_OPTIONS_UNAVAILABLE)
            }
            sync()
        }
    }

    companion object {
        /** How long a gather may stay pending before a later call is allowed to start a new one. */
        const val GATHER_TIMEOUT_MS = 30_000L
    }

    private fun sync() {
        _privacyOptionsRequired.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        val canRequest = info.canRequestAds()
        adsGate.report(canRequest)
        if (canRequest && adsInitialized.compareAndSet(false, true)) {
            ads.initialize(maxContentRating())
        }
    }
}

/**
 * [debugGeographyEea] forces the EEA for testing; it only takes effect on test devices
 * (emulators always are). Never enable it in release builds.
 */
fun buildConsentRequestParameters(
    context: Context,
    debugGeographyEea: Boolean = false,
    testDeviceHashedIds: List<String> = emptyList(),
    tagForUnderAgeOfConsent: Boolean = false,
): ConsentRequestParameters {
    val builder = ConsentRequestParameters.Builder().setTagForUnderAgeOfConsent(tagForUnderAgeOfConsent)
    if (debugGeographyEea) {
        val debug = ConsentDebugSettings.Builder(context)
            .setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
        testDeviceHashedIds.forEach { debug.addTestDeviceHashedId(it) }
        builder.setConsentDebugSettings(debug.build())
    }
    return builder.build()
}
