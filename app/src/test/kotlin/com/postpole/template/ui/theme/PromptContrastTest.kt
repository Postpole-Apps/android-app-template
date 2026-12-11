package com.postpole.template.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG 2.x contrast for the Pro sheet and card in the template's own (non-dynamic) colour schemes.
 * Dynamic colour (Android 12+) uses the wallpaper-derived scheme, whose on-colour roles Material
 * generates to meet the same contrast, so it is not asserted here. Ratios are printed for the PR body.
 */
class PromptContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private data class Pair(val name: String, val fg: (ColorScheme) -> Color, val bg: (ColorScheme) -> Color, val min: Double)

    private val pairs = listOf(
        Pair("sheet title: onSurface on surfaceContainerHigh", { it.onSurface }, { it.surfaceContainerHigh }, 4.5),
        Pair("sheet body: onSurfaceVariant on surfaceContainerHigh", { it.onSurfaceVariant }, { it.surfaceContainerHigh }, 4.5),
        Pair("sheet benefit text: onSurface on surfaceContainerHigh", { it.onSurface }, { it.surfaceContainerHigh }, 4.5),
        Pair("sheet Not now text: primary on surfaceContainerHigh", { it.primary }, { it.surfaceContainerHigh }, 4.5),
        Pair("sheet CTA label: onPrimary on primary", { it.onPrimary }, { it.primary }, 4.5),
        Pair("benefit check icon (non-text): primary on surfaceContainerHigh", { it.primary }, { it.surfaceContainerHigh }, 3.0),
        Pair("card title and body: onSecondaryContainer on secondaryContainer", { it.onSecondaryContainer }, { it.secondaryContainer }, 4.5),
        Pair("card See Pro label: onSecondaryContainer on secondaryContainer", { it.onSecondaryContainer }, { it.secondaryContainer }, 4.5),
    )

    @Test
    fun promptTextPairs_meetWcagAA_inLightAndDark() {
        listOf("light" to LightColors, "dark" to DarkColors).forEach { (mode, scheme) ->
            pairs.forEach { p ->
                val r = ratio(p.fg(scheme), p.bg(scheme))
                println("CONTRAST %s | %s | %.2f:1".format(mode, p.name, r))
                assertTrue("$mode ${p.name} is %.2f:1, needs ${p.min}".format(r), r >= p.min)
            }
        }
    }
}
