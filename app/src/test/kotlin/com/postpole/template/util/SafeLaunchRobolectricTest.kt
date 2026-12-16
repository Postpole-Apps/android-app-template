package com.postpole.template.util

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Robolectric tests for [startExternalActivity] / [launchSafelyOrToast]. A real device throws
 * [ActivityNotFoundException] when nothing resolves an intent; Robolectric does not, so
 * [ResolvingContext] reproduces the framework behaviour on top of the shadow package manager.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafeLaunchRobolectricTest {
    private lateinit var app: Application
    private lateinit var context: ResolvingContext

    /** Throws [ActivityNotFoundException] like the framework when no activity can handle the intent. */
    private class ResolvingContext(base: Context) : ContextWrapper(base) {
        var started: Intent? = null

        override fun startActivity(intent: Intent) {
            if (packageManager.resolveActivity(intent, 0) == null) {
                throw ActivityNotFoundException("No Activity found to handle $intent")
            }
            started = intent
        }
    }

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = ResolvingContext(app)
    }

    private fun registerHandler(intent: Intent) {
        val info = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.example.handler"
                name = "com.example.handler.Main"
            }
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(intent, info)
        shadowOf(app.packageManager).addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = "com.example.handler"
                name = "com.example.handler.Main"
                applicationInfo = app.applicationInfo
            },
        )
    }

    @Test
    fun unhandledIntentReturnsFalseInsteadOfThrowing() {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
        assertFalse(context.startExternalActivity(intent))
        assertNull(context.started)
    }

    @Test
    fun unhandledIntentShowsNoAppToast() {
        context.startExternalActivity(Intent("com.postpole.test.NOBODY_HANDLES_THIS"))
        assertEquals(
            app.getString(com.postpole.template.R.string.no_app_to_handle),
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast(),
        )
    }

    @Test
    fun handledIntentLaunchesAndReturnsTrue() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/page"))
        registerHandler(intent)
        assertTrue(context.startExternalActivity(Intent(intent)))
        val started = context.started
        assertNotNull(started)
        assertEquals(Intent.ACTION_VIEW, started!!.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertNull(org.robolectric.shadows.ShadowToast.getLatestToast())
    }

    @Test
    fun nullDataUriIsHandledWithoutCrash() {
        val intent = Intent(Intent.ACTION_VIEW).setData(null)
        assertFalse(context.startExternalActivity(intent))
    }

    @Test
    fun emptyUriIsHandledWithoutCrash() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(""))
        assertFalse(context.startExternalActivity(intent))
    }

    @Test
    fun malformedUriIsHandledWithoutCrash() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("::not a valid uri %%"))
        assertFalse(context.startExternalActivity(intent))
    }

    @Test
    fun explicitMissingComponentIsHandledWithoutCrash() {
        val intent = Intent().setComponent(ComponentName("com.missing.app", "com.missing.app.Nope"))
        assertFalse(context.startExternalActivity(intent))
    }

    @Test
    fun securityExceptionFromStartActivityReturnsFalse() {
        val denying = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) = throw SecurityException("not exported")
        }
        assertFalse(denying.startExternalActivity(Intent(Intent.ACTION_VIEW)))
    }
}
