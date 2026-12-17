package com.postpole.template

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the build promises in CLAUDE.md: minSdk 26, compileSdk/targetSdk 36 or higher, Play Billing
 * Library 8 or newer, and Firebase Analytics + Crashlytics wired. Read-only: it never edits build files.
 *
 * AD_ID is already covered by [ManifestPermissionsTest] on the merged manifest (a `tools:node="remove"`
 * anywhere would drop the permission there), so it is not repeated here.
 *
 * If this fails, fix the build file named in the message; do not weaken the test.
 */
class BuildRulesTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }
    private val catalogFile = File(root, "gradle/libs.versions.toml")
    private val buildFile = File(root, "app/build.gradle.kts")

    private fun read(file: File): String {
        assertTrue("build file not found: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun minSdkIs26() {
        val actual = BuildRules.intSetting(read(buildFile), "minSdk")
        assertEquals("minSdk in app/build.gradle.kts must be 26", 26, actual)
    }

    @Test
    fun compileAndTargetSdkAre36OrHigher() {
        val text = read(buildFile)
        for (name in listOf("compileSdk", "targetSdk")) {
            val actual = BuildRules.intSetting(text, name)
            assertTrue("$name in app/build.gradle.kts must be 36 or higher, found $actual", actual != null && actual >= 36)
        }
    }

    @Test
    fun billingIs8OrNewer() {
        val major = BuildRules.billingMajor(read(catalogFile))
        assertTrue(
            "billing version in gradle/libs.versions.toml must have major 8 or higher, found major $major",
            major != null && major >= 8,
        )
    }

    @Test
    fun firebaseAnalyticsAndCrashlyticsAreWired() {
        val problems = BuildRules.missingFirebase(read(catalogFile), read(buildFile))
        assertTrue(
            "Firebase Analytics and Crashlytics are required (CLAUDE.md). Missing: $problems",
            problems.isEmpty(),
        )
    }

    // --- parsing helpers on in-memory samples ---

    private val goodCatalog = """
        [versions]
        billing = "9.1.0"
        [libraries]
        firebase-analytics = { module = "com.google.firebase:firebase-analytics" }
        firebase-crashlytics = { module = "com.google.firebase:firebase-crashlytics" }
        [plugins]
        google-services = { id = "com.google.gms.google-services", version.ref = "googleServices" }
        firebase-crashlytics = { id = "com.google.firebase.crashlytics", version.ref = "crashlyticsPlugin" }
    """.trimIndent()

    private val goodBuild = """
        android {
            compileSdk = 36
            defaultConfig {
                minSdk = 26
                targetSdk = 36
            }
        }
        if (file("google-services.json").exists()) {
            apply(plugin = "com.google.gms.google-services")
            apply(plugin = "com.google.firebase.crashlytics")
        }
        dependencies {
            implementation(libs.firebase.analytics)
            implementation(libs.firebase.crashlytics)
        }
    """.trimIndent()

    @Test
    fun parser_acceptsValidSample() {
        assertEquals(26, BuildRules.intSetting(goodBuild, "minSdk"))
        assertEquals(36, BuildRules.intSetting(goodBuild, "compileSdk"))
        assertEquals(36, BuildRules.intSetting(goodBuild, "targetSdk"))
        assertEquals(9, BuildRules.billingMajor(goodCatalog))
        assertTrue(BuildRules.missingFirebase(goodCatalog, goodBuild).isEmpty())
    }

    @Test
    fun parser_seesBadMinSdk() {
        assertEquals(24, BuildRules.intSetting(goodBuild.replace("minSdk = 26", "minSdk = 24"), "minSdk"))
        assertNull(BuildRules.intSetting("android { }", "minSdk"))
    }

    @Test
    fun parser_seesOldBilling() {
        assertEquals(7, BuildRules.billingMajor(goodCatalog.replace("9.1.0", "7.1.1")))
        assertNull(BuildRules.billingMajor("[versions]\nroom = \"2.8.1\""))
    }

    @Test
    fun parser_seesMissingPlugin() {
        val noCrashlyticsPlugin = goodBuild.replace("apply(plugin = \"com.google.firebase.crashlytics\")", "")
        assertEquals(
            listOf("plugin com.google.firebase.crashlytics in app/build.gradle.kts"),
            BuildRules.missingFirebase(goodCatalog, noCrashlyticsPlugin),
        )
        val noAnalytics = goodBuild.replace("implementation(libs.firebase.analytics)", "")
        assertEquals(
            listOf("library firebase-analytics in app/build.gradle.kts"),
            BuildRules.missingFirebase(goodCatalog, noAnalytics),
        )
        val noCatalogPlugin = goodCatalog.replace("com.google.gms.google-services", "x")
        assertEquals(
            listOf("plugin com.google.gms.google-services in gradle/libs.versions.toml"),
            BuildRules.missingFirebase(noCatalogPlugin, goodBuild),
        )
    }
}

internal object BuildRules {

    /** Value of `name = 36` in a Kotlin DSL build script, or null. */
    fun intSetting(buildScript: String, name: String): Int? =
        Regex("""\b$name\s*=\s*(\d+)""").find(buildScript)?.groupValues?.get(1)?.toInt()

    /** Major version of `billing = "x.y.z"` in a version catalog, or null if absent or unparsable. */
    fun billingMajor(catalog: String): Int? =
        Regex("""(?m)^\s*billing\s*=\s*"(\d+)[^"]*"""").find(catalog)?.groupValues?.get(1)?.toInt()

    /** Human-readable list of missing Firebase Analytics / Crashlytics libraries and plugins. */
    fun missingFirebase(catalog: String, buildScript: String): List<String> = buildList {
        for (plugin in listOf("com.google.gms.google-services", "com.google.firebase.crashlytics")) {
            if (!catalog.contains("\"$plugin\"")) add("plugin $plugin in gradle/libs.versions.toml")
            if (!buildScript.contains("\"$plugin\"")) add("plugin $plugin in app/build.gradle.kts")
        }
        for (lib in listOf("firebase-analytics", "firebase-crashlytics")) {
            val declared = Regex("""(?m)^\s*$lib\s*=\s*\{\s*module\s*=\s*"com\.google\.firebase:$lib"""")
            if (!declared.containsMatchIn(catalog)) add("library $lib in gradle/libs.versions.toml")
            if (!buildScript.contains("libs.${lib.replace('-', '.')}")) add("library $lib in app/build.gradle.kts")
        }
    }
}
