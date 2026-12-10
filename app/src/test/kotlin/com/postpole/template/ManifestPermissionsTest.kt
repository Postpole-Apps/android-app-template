package com.postpole.template

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The merged debug manifest must not gain permissions when libraries are added. Adding `:core`
 * (UMP, firebase-config) added none: every entry below already came from the app manifest or from the
 * existing Firebase Analytics, Play Billing and AndroidX libraries.
 *
 * If this fails after adding a library, don't edit the list: find out which library added the permission
 * (app/build/outputs/logs/manifest-merger-debug-report.txt) and raise it on the issue first.
 */
class ManifestPermissionsTest {

    private val expected = setOf(
        "android.permission.INTERNET",
        "com.google.android.gms.permission.AD_ID", // kept ON for Google Ads; never tools:node="remove"
        "com.android.vending.BILLING",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.WAKE_LOCK",
        "com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE",
        "android.permission.ACCESS_ADSERVICES_ATTRIBUTION",
        "android.permission.ACCESS_ADSERVICES_AD_ID",
        "com.postpole.template.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    )

    private fun mergedManifest(): String {
        // The unit test task depends on :app:processDebugManifest (see app/build.gradle.kts).
        val file = File("build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml")
        assertTrue("merged manifest not found at ${file.absolutePath}", file.exists())
        return file.readText()
    }

    @Test
    fun noNewPermissions() {
        val permissions = Regex("""<uses-permission\s[^>]*android:name="([^"]+)"""")
            .findAll(mergedManifest())
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(expected, permissions)
    }

    @Test
    fun adIdPermissionIsNotRemoved() {
        val manifest = mergedManifest()
        assertTrue(manifest.contains("com.google.android.gms.permission.AD_ID"))
        val removed = Regex("""<uses-permission\s[^>]*(AD_ID|ADSERVICES)[^>]*tools:node="remove"""")
        assertTrue("AD_ID / ADSERVICES permissions must not be removed", !removed.containsMatchIn(manifest))
    }
}
