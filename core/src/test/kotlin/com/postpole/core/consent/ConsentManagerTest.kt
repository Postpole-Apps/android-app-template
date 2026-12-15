package com.postpole.core.consent

import android.app.Activity
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.postpole.core.prompt.RecordingAnalytics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Proxy

/** UMP's ConsentInformation is a Google Play services interface; a dynamic proxy keeps this test free of it. */
private class FakeConsentInfo {
    @Volatile var canRequest = false
    @Volatile var optionsRequired = false
    var updateFailure: FormError? = null
    var respondToUpdate = true
    var updateCalls = 0

    val info: ConsentInformation = Proxy.newProxyInstance(
        ConsentInformation::class.java.classLoader,
        arrayOf(ConsentInformation::class.java),
    ) { _, method, args ->
        when (method.name) {
            "canRequestAds" -> canRequest
            "getPrivacyOptionsRequirementStatus" ->
                if (optionsRequired) {
                    ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                } else {
                    ConsentInformation.PrivacyOptionsRequirementStatus.NOT_REQUIRED
                }
            "requestConsentInfoUpdate" -> {
                updateCalls++
                if (respondToUpdate) {
                    val failure = updateFailure
                    if (failure == null) {
                        (args[2] as ConsentInformation.OnConsentInfoUpdateSuccessListener).onConsentInfoUpdateSuccess()
                    } else {
                        (args[3] as ConsentInformation.OnConsentInfoUpdateFailureListener).onConsentInfoUpdateFailure(failure)
                    }
                }
                null
            }
            else -> when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Integer.TYPE -> 0
                else -> null
            }
        }
    } as ConsentInformation
}

private class FakeForms(private val info: FakeConsentInfo) : ConsentForms {
    var formError: ConsentException? = null
    var grantsConsent = true
    var optionsError: ConsentException? = null
    var formCalls = 0

    override fun loadAndShowIfRequired(activity: Activity, onDismissed: (ConsentException?) -> Unit) {
        formCalls++
        if (grantsConsent) info.canRequest = true
        onDismissed(formError)
    }

    override fun showPrivacyOptions(activity: Activity, onDismissed: (ConsentException?) -> Unit) = onDismissed(optionsError)
}

@RunWith(RobolectricTestRunner::class)
class ConsentManagerTest {
    private val info = FakeConsentInfo()
    private val forms = FakeForms(info)
    private val analytics = RecordingAnalytics()
    private val initRatings = mutableListOf<String>()
    private var rating = "PG"
    private val activity = Activity()
    private val params = ConsentRequestParameters.Builder().build()

    private fun manager() = ConsentManager(info.info, forms, { initRatings += it }, analytics) { rating }

    @Test fun gather_success_showsFormThenInitialisesAdsOnce() {
        val m = manager()
        assertFalse(m.canRequestAds())
        m.gatherConsent(activity, params)
        assertEquals(1, forms.formCalls)
        assertTrue(m.canRequestAds())
        assertEquals(listOf("PG"), initRatings)
        assertTrue(analytics.nonFatals.isEmpty())
    }

    @Test fun initializer_calledOnceOnlyWhenCanRequestAds() {
        forms.grantsConsent = false
        val m = manager()
        m.gatherConsent(activity, params)
        m.refresh()
        assertTrue("no init while canRequestAds is false", initRatings.isEmpty())

        info.canRequest = true
        m.refresh()
        m.refresh()
        m.gatherConsent(activity, params)
        assertEquals(1, initRatings.size)
    }

    @Test fun initializer_receivesMaxContentRating() {
        rating = "G"
        info.canRequest = true
        manager().gatherConsent(activity, params)
        assertEquals(listOf("G"), initRatings)
    }

    @Test fun consentFromEarlierSession_initialisesWithoutWaitingForTheUpdate() {
        info.canRequest = true
        info.respondToUpdate = false // the network call never answers; the app must not wait for it
        manager().gatherConsent(activity, params)
        assertEquals(1, initRatings.size)
    }

    @Test fun infoUpdateFailure_recordsNonFatal_noInit() {
        info.updateFailure = FormError(3, "no network")
        val m = manager()
        m.gatherConsent(activity, params)
        assertEquals(1, analytics.nonFatals.size)
        assertTrue(analytics.nonFatals.single() is ConsentException)
        assertFalse(m.canRequestAds())
        assertTrue(initRatings.isEmpty())
        assertEquals(0, forms.formCalls)
    }

    @Test fun infoUpdateFailure_allowsALaterRetry() {
        info.updateFailure = FormError(3, "no network")
        val m = manager()
        m.gatherConsent(activity, params)
        info.updateFailure = null
        m.gatherConsent(activity, params)
        assertEquals(2, info.updateCalls)
        assertEquals(1, initRatings.size)
    }

    @Test fun formFailure_stillSyncs() {
        forms.formError = ConsentException(1, "form failed")
        info.optionsRequired = true
        val m = manager()
        m.gatherConsent(activity, params)
        assertEquals(1, analytics.nonFatals.size)
        // sync() still ran: consent state read, options row state updated, ads initialised.
        assertTrue(m.privacyOptionsRequired.value)
        assertEquals(1, initRatings.size)
    }

    @Test fun gatherWhileInFlight_doesNotRequestTwice() {
        info.respondToUpdate = false
        val m = manager()
        m.gatherConsent(activity, params)
        m.gatherConsent(activity, params)
        assertEquals(1, info.updateCalls)
    }

    @Test fun umpCallbackNeverArrives_laterGatherProceedsAfterTimeout() {
        var now = 1_000L
        info.respondToUpdate = false
        val m = ConsentManager(info.info, forms, { initRatings += it }, analytics, { now })
        m.gatherConsent(activity, params)
        now += ConsentManager.GATHER_TIMEOUT_MS - 1
        m.gatherConsent(activity, params)
        assertEquals("still within the timeout", 1, info.updateCalls)

        now += 1
        info.respondToUpdate = true
        m.gatherConsent(activity, params)
        assertEquals(2, info.updateCalls)
        assertEquals(1, forms.formCalls)
        assertEquals(1, initRatings.size)
    }

    @Test fun abandonedGather_lateCallbackDoesNotUnblockTheNewOne() {
        var now = 0L
        var staleSuccess: ConsentInformation.OnConsentInfoUpdateSuccessListener? = null
        val proxyInfo = Proxy.newProxyInstance(
            ConsentInformation::class.java.classLoader,
            arrayOf(ConsentInformation::class.java),
        ) { _, method, args ->
            when (method.name) {
                "requestConsentInfoUpdate" -> {
                    info.updateCalls++
                    if (staleSuccess == null) staleSuccess = args[2] as ConsentInformation.OnConsentInfoUpdateSuccessListener
                    null
                }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    else -> null
                }
            }
        } as ConsentInformation
        val m = ConsentManager(proxyInfo, forms, { initRatings += it }, analytics, { now })
        m.gatherConsent(activity, params)
        now += ConsentManager.GATHER_TIMEOUT_MS
        m.gatherConsent(activity, params) // second attempt, also pending
        staleSuccess!!.onConsentInfoUpdateSuccess() // first attempt finally answers
        m.gatherConsent(activity, params)
        assertEquals("second attempt is still in flight", 2, info.updateCalls)
    }

    @Test fun adsGate_defaultsToFalse_beforeAnyConsentResult() {
        assertFalse(manager().adsGate.canRequestAds.value)
    }

    @Test fun adsGate_notRequiredYet_staysFalse() {
        forms.grantsConsent = false
        val m = manager()
        m.gatherConsent(activity, params)
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun adsGate_granted_becomesTrue() {
        val m = manager()
        m.gatherConsent(activity, params)
        assertTrue(m.adsGate.canRequestAds.value)
    }

    @Test fun adsGate_denied_staysFalse() {
        forms.grantsConsent = false
        info.canRequest = false
        val m = manager()
        m.gatherConsent(activity, params)
        m.refresh()
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun adsGate_error_staysFalse() {
        info.updateFailure = FormError(3, "no network")
        val m = manager()
        m.gatherConsent(activity, params)
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun adsGate_callbackNeverFires_staysFalse() {
        info.respondToUpdate = false
        val m = manager()
        m.gatherConsent(activity, params)
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun adsGate_followsConsentWithdrawn() {
        val m = manager()
        m.gatherConsent(activity, params)
        info.canRequest = false
        m.refresh()
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun privacyOptionsRequired_followsConsentInformation() {
        val m = manager()
        assertFalse(m.privacyOptionsRequired.value)
        info.optionsRequired = true
        m.refresh()
        assertTrue(m.privacyOptionsRequired.value)
    }

    @Test fun privacyOptionsFailure_emitsEvent() = runBlocking {
        forms.optionsError = ConsentException(2, "no form")
        val m = manager()
        m.showPrivacyOptions(activity)
        assertEquals(ConsentEvent.PRIVACY_OPTIONS_UNAVAILABLE, withTimeout(10_000) { m.events.first() })
        assertEquals(1, analytics.nonFatals.size)
    }

    @Test fun privacyOptionsSuccess_emitsNothing_andRefreshesState() {
        info.optionsRequired = true
        val m = manager()
        m.showPrivacyOptions(activity)
        assertTrue(analytics.nonFatals.isEmpty())
        assertTrue(m.privacyOptionsRequired.value)
    }
}
