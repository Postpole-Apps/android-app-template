package com.postpole.template

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The launcher icon must be adaptive (with a monochrome layer) and the app must opt in to predictive back. */
class AdaptiveIconTest {

    private fun read(path: String): String {
        val file = File(path)
        assertTrue("missing " + file.absolutePath, file.exists())
        return file.readText()
    }

    private fun mergedManifest() =
        read("build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml")

    @Test
    fun launcherIconsAreAdaptiveWithMonochrome() {
        for (name in listOf("ic_launcher", "ic_launcher_round")) {
            val xml = read("src/main/res/mipmap-anydpi-v26/" + name + ".xml")
            assertTrue(name + " is not adaptive", xml.contains("<adaptive-icon"))
            for (layer in listOf("foreground", "background", "monochrome")) {
                val ref = "<" + layer + " android:drawable=\"@drawable/ic_launcher_" + layer + "\""
                assertTrue(name + " lacks " + layer, xml.contains(ref))
                read("src/main/res/drawable/ic_launcher_" + layer + ".xml")
            }
        }
    }

    @Test
    fun manifestUsesAdaptiveIconsAndPredictiveBack() {
        val manifest = mergedManifest()
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue(manifest.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))
        assertTrue(manifest.contains("android:enableOnBackInvokedCallback=\"true\""))
    }
}
