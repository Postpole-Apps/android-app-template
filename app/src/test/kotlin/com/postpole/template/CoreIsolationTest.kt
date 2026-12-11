package com.postpole.template

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * `scripts/new-app.sh` rewrites the template package, so `:core` (package `com.postpole.core`) must never
 * contain it, and the script must never touch `core/`. CI-safe: only reads files and runs a dry run.
 */
class CoreIsolationTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    private val templatePackage = "com.postpole." + "template"

    private fun coreFiles() = File(root, "core/src").walkTopDown().filter { it.isFile }.toList()

    @Test
    fun coreSources_neverMentionTheTemplatePackageOrItsSymbols() {
        val files = coreFiles()
        assertTrue("core/src not found under $root", files.isNotEmpty())
        val banned = listOf(templatePackage, "Template" + "App", "Template" + "Theme", "Theme." + "Template")
        files.forEach { file ->
            val text = file.readText()
            banned.forEach { assertFalse("${file.relativeTo(root)} contains $it", text.contains(it)) }
        }
    }

    @Test
    fun coreModule_usesItsOwnNamespace() {
        assertTrue(File(root, "core/build.gradle.kts").readText().contains("namespace = \"com.postpole.core\""))
        val kotlinFiles = File(root, "core/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
        kotlinFiles.forEach {
            assertTrue("${it.name} is not in com.postpole.core", it.readText().lines().first { l -> l.startsWith("package ") }.startsWith("package com.postpole.core"))
        }
    }

    @Test
    fun newAppScript_dryRun_leavesCoreUntouched() {
        // In an app already created by new-app.sh (as in the CI new-app-script job) the template package is gone
        // and the script correctly refuses to run again, so there is nothing to check.
        assumeTrue(
            "template package already renamed",
            File(root, "app/src/main/kotlin/" + templatePackage.replace('.', '/')).isDirectory,
        )
        val process = ProcessBuilder("bash", "scripts/new-app.sh", "--dry-run", "com.postpole.myapp", "My App")
            .directory(root)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue("new-app.sh dry run timed out", process.waitFor(60, TimeUnit.SECONDS))
        // The script needs bash 4+; on an older bash there is nothing to check.
        assumeTrue(output, !output.contains("needs bash 4"))
        assertEquals(output, 0, process.exitValue())
        assertTrue("dry run did not run: $output", output.contains("[dry-run]"))
        assertFalse("dry run mentions core/:\n$output", output.contains("core/"))
        // And a dry run writes nothing: the core sources still use their own package.
        assertTrue(File(root, "core/src/main/kotlin/com/postpole/core").isDirectory)
    }

    @Test
    fun noMobileAdsSdk_inCoreOrApp() {
        listOf("core/build.gradle.kts", "app/build.gradle.kts", "gradle/libs.versions.toml").forEach {
            assertFalse("$it references the Mobile Ads SDK", File(root, it).readText().contains("play-services-ads"))
        }
    }
}
