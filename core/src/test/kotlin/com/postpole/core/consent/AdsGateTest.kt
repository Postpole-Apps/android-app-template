package com.postpole.core.consent

import android.app.Activity
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.postpole.core.prompt.RecordingAnalytics
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Proxy

/** Fake consent source: scripted `canRequestAds()` and update callback behaviour. */
private class FakeSource {
    @Volatile var canRequest = false
    var failure: com.google.android.ump.FormError? = null
    var fireCallback = true

    val info: ConsentInformation = Proxy.newProxyInstance(
        ConsentInformation::class.java.classLoader,
        arrayOf(ConsentInformation::class.java),
    ) { _, method, args ->
        when (method.name) {
            "canRequestAds" -> canRequest
            "requestConsentInfoUpdate" -> {
                if (fireCallback) {
                    val f = failure
                    if (f == null) {
                        (args[2] as ConsentInformation.OnConsentInfoUpdateSuccessListener).onConsentInfoUpdateSuccess()
                    } else {
                        (args[3] as ConsentInformation.OnConsentInfoUpdateFailureListener).onConsentInfoUpdateFailure(f)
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

@RunWith(RobolectricTestRunner::class)
class AdsGateTest {
    private val source = FakeSource()
    private val activity = Activity()
    private val params = ConsentRequestParameters.Builder().build()

    /** [grants] decides whether showing the form flips the source to "can request ads". */
    private fun manager(grants: Boolean = false) = ConsentManager(
        source.info,
        object : ConsentForms {
            override fun loadAndShowIfRequired(activity: Activity, onDismissed: (ConsentException?) -> Unit) {
                if (grants) source.canRequest = true
                onDismissed(null)
            }

            override fun showPrivacyOptions(activity: Activity, onDismissed: (ConsentException?) -> Unit) = onDismissed(null)
        },
        { },
        RecordingAnalytics(),
    )

    @Test fun defaultIsFalse() {
        assertFalse(AdsGate().canRequestAds.value)
        assertFalse(manager().adsGate.canRequestAds.value)
    }

    @Test fun consentNotRequiredYet_staysFalse() {
        val m = manager()
        m.gatherConsent(activity, params)
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun consentGranted_becomesTrue() {
        val m = manager(grants = true)
        m.gatherConsent(activity, params)
        assertTrue(m.adsGate.canRequestAds.value)
    }

    @Test fun consentDenied_staysFalse() {
        val m = manager(grants = false)
        m.gatherConsent(activity, params)
        m.refresh()
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun error_staysFalse() {
        source.failure = com.google.android.ump.FormError(3, "no network")
        val m = manager(grants = true)
        m.gatherConsent(activity, params)
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun callbackNeverFires_staysFalse() {
        source.fireCallback = false
        val m = manager(grants = true)
        m.gatherConsent(activity, params)
        assertFalse(m.adsGate.canRequestAds.value)
    }

    @Test fun consentWithdrawnLater_returnsToFalse() {
        val m = manager(grants = true)
        m.gatherConsent(activity, params)
        assertTrue(m.adsGate.canRequestAds.value)
        source.canRequest = false
        m.refresh()
        assertFalse(m.adsGate.canRequestAds.value)
    }
}
