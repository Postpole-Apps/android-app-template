package com.postpole.template

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The app declares its supported locales so Android 13+ can offer a per-app language picker. */
class LocaleConfigTest {

    private fun read(path: String): String {
        val file = File(path)
        assertTrue("missing " + file.absolutePath, file.exists())
        return file.readText()
    }

    private fun locales(): List<String> =
        Regex("<locale\\s+android:name=\"([^\"]+)\"")
            .findAll(read("src/main/res/xml/locales_config.xml"))
            .map { it.groupValues[1] }
            .toList()

    @Test
    fun manifestPointsAtLocaleConfig() {
        val manifest = read("src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:localeConfig=\"@xml/locales_config\""))
    }

    @Test
    fun localeConfigListsAtLeastEnglish() {
        assertTrue("en missing from locales_config.xml", "en" in locales())
    }

    @Test
    fun everyListedLocaleHasMatchingStrings() {
        for (locale in locales().filter { it != "en" }) {
            // BCP 47 "pt-BR" maps to resource qualifier "pt-rBR".
            val parts = locale.split("-")
            val qualifier = if (parts.size == 1) parts[0] else parts[0] + "-r" + parts[1]
            val file = File("src/main/res/values-" + qualifier + "/strings.xml")
            assertTrue("locale " + locale + " has no " + file.path, file.exists())
        }
        assertEquals(locales().distinct(), locales())
    }
}
